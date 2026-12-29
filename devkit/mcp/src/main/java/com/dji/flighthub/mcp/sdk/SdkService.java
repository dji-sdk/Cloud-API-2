/*
 * Copyright 2025-2026 DJI. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.dji.flighthub.mcp.sdk;

import com.dji.flighthubsdk.FlightHubSDK;
import com.dji.flighthubsdk.bean.FlightHubSdkConfig;
import com.dji.flighthubsdk.bean.HeaderKeyValue;
import com.dji.flighthubsdk.core.Dock;
import com.dji.flighthubsdk.core.Drone;
import com.dji.flighthubsdk.core.FlightHubSdkManager;
import com.dji.flighthubsdk.core.Workspace;
import com.dji.flighthubsdk.generated.FlightHubSdkErrorCode;
import com.dji.flighthubsdk.generated.FlightHubSdk;
import com.dji.flighthubsdk.generated.IWorkspace;
import com.dji.flighthub.mcp.config.FlightHubProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * FlightHub SDK 服务封装层，为 MCP Tools 提供同步接口。
 * 负责 SDK 生命周期管理（初始化/关闭）及实例获取。
 *
 * <p>SDK 调用流程（2.0 新版，session 管理已移除）:
 * <ol>
 *   <li>FlightHubSDK.initialize(config)</li>
 *   <li>FlightHubSDK.setHttpHeaders / setWebSocketAuthHeaders</li>
 *   <li>FlightHubSdkManager.getWorkspaceInstance() → Workspace（无需 sessionId）</li>
 *   <li>FlightHubSdkManager.getDroneInstance(sn) → Drone</li>
 *   <li>FlightHubSdkManager.getDockInstance(sn) → Dock</li>
 * </ol>
 *
 * @author DJI FlightHub SDK Team
 */
@Service
public class SdkService {

    private static final Logger log = LoggerFactory.getLogger(SdkService.class);

    /** 自动探测相机 payload_index 的超时时间（秒） */
    private static final int PAYLOAD_INDEX_DETECT_TIMEOUT_SECONDS = 5;

    /**
     * Mock 模式环境变量名
     */
    private static final String ENV_MOCK_MODE = "FH_MOCK";

    /**
     * SDK 默认 session ID（无 workspace 绑定时使用）
     */
    private static final long DEFAULT_SESSION_ID = 1L;

    /**
     * MCP 期望的 SDK 主版本前缀（与 pom.xml 中声明的 flight-hub-sdk 版本一致）
     */
    private static final String EXPECTED_SDK_VERSION_PREFIX = "2.";

    private static final String AUTH_HEADER_KEY = "Authorization";
    private static final String AUTH_BEARER_PREFIX = "Bearer ";

    /** 平台网关 isv-webhook-auth 插件要求的元 header，值为逗号分隔的鉴权 header 名列表 */
    private static final String GATEWAY_AUTH_KEYS_HEADER = "auth_keys";

    /** 部署模板中的占位鉴权值，不能作为真实用户发送到网关 */
    private static final String GATEWAY_AUTH_PLACEHOLDER = "your-auth-value";

    /** 未配置 FH_SERVER_ADDRESS 时允许的本地默认地址 host */
    private static final String DEFAULT_ALLOWED_HOST = "localhost";

    /**
     * Mock 模式标记（启动时从环境变量读取，运行期间不变）
     */
    private final boolean mockMode = "true".equalsIgnoreCase(System.getenv(ENV_MOCK_MODE));

    private volatile boolean initialized = false;
    private volatile long sdkSessionId = -1;
    private volatile Workspace workspace;

    /** 区分原生 SDK 已尝试启动与业务连接已验证，失败时仍需释放原生资源 */
    private boolean sdkInitializationAttempted;

    /**
     * 原生 SDK 核心（initialize + 鉴权头 + Workspace）是否已就绪。
     *
     * <p>与 {@link #initialized} 的区别：核心就绪但工作空间验证失败（如网关鉴权 401）时，
     * 不能调用 {@link #shutdown()}——3.3.7 的 Linux 原生库在该场景下会 SIGSEGV 打死进程。
     * 此时保留 SDK 实例，下次连接直接复用并重新验证。
     */
    private boolean sdkCoreReady;

    /** 连接配置（TLS 校验开关 / CA 路径从 {@code flighthub.server.*} 读取） */
    private final FlightHubProperties properties;

    /**
     * 测试用构造器：使用默认连接配置（WSS 证书校验开启，无自定义 CA）。
     */
    public SdkService() {
        this(new FlightHubProperties());
    }

    /**
     * Spring 注入构造器。
     *
     * @param properties 连接配置
     */
    @Autowired
    public SdkService(FlightHubProperties properties) {
        this.properties = properties;
    }

    /**
     * 初始化 SDK 并注册 workspace session。
     * 若 FH_MOCK=true，跳过真实 SDK 初始化。
     *
     * @param serverAddress             服务器地址
     * @param port                      服务器端口
     * @param accessToken               认证 Token（可为 null）
     * @param workspaceUuid             工作空间 UUID（可为 null）
     * @param notificationServerAddress WebSocket 通知服务器地址，格式如 ws://host:port/path（可为 null，SDK 自动推断）
     * @return sessionId (>0 表示成功), -1 表示失败
     */
    public synchronized long initialize(String serverAddress, int port, String accessToken, String workspaceUuid,
                                        String notificationServerAddress) {
        return initialize(serverAddress, port, accessToken, workspaceUuid, notificationServerAddress,
                properties.getAuth().getHttpAuthKey(), properties.getAuth().getHttpAuthValue());
    }

    /**
     * 初始化 SDK 并注册 workspace session（含平台网关鉴权头）。
     * 若 FH_MOCK=true，跳过真实 SDK 初始化。
     *
     * @param serverAddress             服务器地址
     * @param port                      服务器端口
     * @param accessToken               认证 Token（可为 null）
     * @param workspaceUuid             工作空间 UUID（可为 null）
     * @param notificationServerAddress WebSocket 通知服务器地址，格式如 ws://host:port/path（可为 null，SDK 自动推断）
     * @param httpAuthKey               平台网关鉴权 header key（如 "user_id"，可为 null）
     * @param httpAuthValue             平台网关鉴权 header value（如 "your-auth-value"，可为 null；占位示例需按平台实际配置）
     * @return sessionId (>0 表示成功), -1 表示失败
     */
    public synchronized long initialize(String serverAddress, int port, String accessToken, String workspaceUuid,
                                        String notificationServerAddress, String httpAuthKey, String httpAuthValue) {
        return initializeInternal(serverAddress, port, accessToken, workspaceUuid, notificationServerAddress,
                httpAuthKey, httpAuthValue, false);
    }

    /**
     * 初始化 SDK，并允许连接目标由本地 stdio 用户经 elicitation 确认后指定。
     *
     * <p>仅限本地 stdio 传输使用（调用方为持有本机配置权限的用户）：当默认地址连接失败时，
     * 用户在本地交互表单中填写真实服务器地址后通过本方法重试。SSE 远程模式必须使用严格白名单重载
     * {@link #initialize(String, int, String, String, String, String, String)}，
     * 禁止由远程调用方指定连接目标。
     *
     * <p>即使允许指定目标，通知地址仍必须与 HTTP 目标同 host，防止仅改写通知通道。
     *
     * @param serverAddress             服务器地址
     * @param port                      服务器端口
     * @param accessToken               认证 Token（可为 null）
     * @param workspaceUuid             工作空间 UUID（可为 null）
     * @param notificationServerAddress WebSocket 通知服务器地址
     * @param httpAuthKey               平台网关鉴权 header key（如 "user_id"，可为 null）
     * @param httpAuthValue             平台网关鉴权 header value（可为 null）
     * @return sessionId (>0 表示成功), -1 表示失败
     */
    public synchronized long initializeTrustedLocalTarget(String serverAddress, int port, String accessToken,
                                                         String workspaceUuid, String notificationServerAddress,
                                                         String httpAuthKey, String httpAuthValue) {
        return initializeInternal(serverAddress, port, accessToken, workspaceUuid, notificationServerAddress,
                httpAuthKey, httpAuthValue, true);
    }

    private long initializeInternal(String serverAddress, int port, String accessToken, String workspaceUuid,
                                    String notificationServerAddress, String httpAuthKey, String httpAuthValue,
                                    boolean allowCustomTarget) {
        if (isMockMode()) {
            if (initialized) {
                return sdkSessionId;
            }
            log.info("*** MOCK MODE *** Skipping real SDK initialization");
            this.sdkSessionId = DEFAULT_SESSION_ID;
            // Mock 模式不依赖真实 SDK，直接创建虚拟 Workspace 供 mock 路径工具使用
            this.workspace = new Workspace(null);
            this.initialized = true;
            return DEFAULT_SESSION_ID;
        }

        // 白名单校验：SDK 初始化目标必须来自服务端配置，禁止调用方指定的任意地址。
        // access token 随 SDK 所有出站请求（HTTP/WS）携带，目标被改写即导致凭据外发。
        if (!isAllowedTarget(serverAddress, notificationServerAddress, allowCustomTarget)) {
            return -1;
        }

        // 核心已就绪但上次验证失败时，不复用 shutdown：保留实例并重新验证即可。
        if (!initialized && sdkInitializationAttempted && !sdkCoreReady) {
            shutdown();
            if (sdkInitializationAttempted) {
                log.error("SDK cleanup is still pending; restart the container before reconnecting");
                return -1;
            }
        }
        boolean wasInitialized = initialized;
        try {
            validateGatewayAuth(httpAuthKey, httpAuthValue);
            if (!sdkCoreReady) {
                sdkInitializationAttempted = true;
                initializeSdkCore(serverAddress, port, notificationServerAddress);
                setAuthHeaders(accessToken, httpAuthKey, httpAuthValue);
                registerWorkspace(workspaceUuid, accessToken);
                sdkCoreReady = true;
            }
            // TCP 可达或 Workspace 非空都不代表网关鉴权成功，必须验证真实只读请求。
            verifyWorkspaceConnection();

            this.initialized = true;
            logAndValidateSdkVersion();
            log.info("SDK initialized successfully: sessionId={}", sdkSessionId);
            return sdkSessionId > 0 ? sdkSessionId : DEFAULT_SESSION_ID;

        } catch (Exception e) {
            log.error("SDK initialization error: {}", e.getMessage(), e);
            // 新客户端重验失败不能关闭其他 session 正在使用的共享实例。
            // 核心已就绪（鉴权/工作空间验证失败）时同样不能 shutdown：
            // 3.3.7 Linux 原生库在 401 后 shutdown 会 SIGSEGV，保留实例供下次重试。
            if (!wasInitialized && !sdkCoreReady) {
                shutdown();
            }
            return -1;
        }
    }

    /**
     * 关闭 SDK 并释放所有资源。
     */
    public synchronized void shutdown() {
        try {
            if (sdkInitializationAttempted) {
                FlightHubSdkErrorCode result = FlightHubSDK.shutdown();
                if (result != FlightHubSdkErrorCode.SUCCESS
                        && result != FlightHubSdkErrorCode.ERROR_NOT_INITIALIZED) {
                    throw new IllegalStateException("SDK shutdown failed: " + result
                            + "; restart the container if cleanup cannot succeed");
                }
                sdkInitializationAttempted = false;
                log.info("SDK shutdown complete");
            }
        } catch (Exception e) {
            log.error("SDK shutdown error: {}", e.getMessage(), e);
        } finally {
            initialized = false;
            sdkCoreReady = false;
            sdkSessionId = -1;
            workspace = null;
        }
    }

    /**
     * 判断当前是否为 Mock 模式。
     *
     * @return true 表示 Mock 模式
     */
    public boolean isMockMode() {
        return mockMode;
    }

    public boolean isInitialized() {
        return initialized;
    }

    public long getSdkSessionId() {
        return sdkSessionId;
    }

    public Workspace getWorkspace() {
        return workspace;
    }

    /**
     * 根据 SN 获取 Drone 实例。
     *
     * @param sn 设备序列号
     * @return Drone 实例，未找到或 Mock 模式下返回 null
     */
    public Drone getDrone(String sn) {
        if (!initialized || sn == null) {
            return null;
        }
        if (isMockMode()) {
            return null;
        }
        return FlightHubSdkManager.getDroneInstance(sn);
    }

    /**
     * 根据 SN 获取 Dock 实例。
     *
     * @param sn 设备序列号
     * @return Dock 实例，未找到或 Mock 模式下返回 null
     */
    public Dock getDock(String sn) {
        if (!initialized || sn == null) {
            return null;
        }
        if (isMockMode()) {
            return null;
        }
        return FlightHubSdkManager.getDockInstance(sn);
    }

    /**
     * 自动发现无人机当前挂载的第一个相机 payload_index。
     * 通过 {@code DroneOsdModule.listenAircraftPayloadsCamerasList} 订阅一次获取相机列表，
     * 过滤出相机类型负载（排除喊话器、闪光灯等非相机负载）。
     *
     * @param drone 无人机实例
     * @return 发现到的相机 payloadIndex（如 "53-0-0"），超时或无相机时返回 null
     */
    public String resolvePayloadIndex(Drone drone) {
        if (drone == null) {
            return null;
        }
        com.dji.flighthubsdk.core.DroneOsdModule osdModule = drone.getDroneOsdModule();
        if (osdModule == null) {
            log.warn("resolvePayloadIndex: DroneOsdModule unavailable");
            return null;
        }

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<String> result = new AtomicReference<>(null);

        int listenId = osdModule.listenAircraftPayloadsCamerasList(cameras -> {
            if (cameras != null) {
                List<com.dji.flighthubsdk.bean.AircraftPayloadCameraInfo> list = cameras.getCamerasList();
                if (list != null && !list.isEmpty()) {
                    String idx = list.get(0).getPayloadIndex();
                    if (idx != null && !idx.isBlank()) {
                        if (result.compareAndSet(null, idx)) {
                            latch.countDown();
                        }
                    }
                }
            }
        });

        if (listenId < 0) {
            log.warn("resolvePayloadIndex: listenAircraftPayloadsCamerasList failed, listenId={}", listenId);
            return null;
        }

        try {
            boolean received = latch.await(PAYLOAD_INDEX_DETECT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!received) {
                log.warn("resolvePayloadIndex: timeout waiting for camera payloads list");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("resolvePayloadIndex: interrupted");
        } finally {
            osdModule.cancelListenAircraftPayloadsCamerasList(listenId);
        }

        log.info("resolvePayloadIndex: resolved={}", result.get());
        return result.get();
    }

    public String getSdkVersion() {
        return FlightHubSDK.getVersion();
    }

    // ==================== Private Methods ====================

    /**
     * 网关鉴权可不启用；启用时 key/value 必须成对配置，且不能使用模板占位值。
     */
    private void validateGatewayAuth(String key, String value) {
        boolean hasKey = key != null && !key.isBlank();
        boolean hasValue = value != null && !value.isBlank();
        if (hasKey != hasValue || (hasValue && GATEWAY_AUTH_PLACEHOLDER.equals(value.trim()))) {
            throw new IllegalArgumentException("Configure FH_HTTP_AUTH_KEY and FH_HTTP_AUTH_VALUE together; "
                    + "the value must identify a registered platform user with workspace access, not a placeholder.");
        }
    }

    /**
     * 在报告连接成功前验证工作空间访问权限，空设备列表同样表示请求成功。
     */
    private void verifyWorkspaceConnection() {
        CompletableFuture<Void> future = new CompletableFuture<>();
        workspace.getDeviceManageModule().getDeviceList((devices, error) -> {
            if (error == null || !error.isSuccess()) {
                String detail = error == null ? "missing SDK error result"
                        : "SDK=" + error.getErrorCode() + ", http=" + error.getHttpCode()
                                + ", server=" + error.getServerCode();
                future.completeExceptionally(new SdkCallbackBridge.SdkException(
                        error == null ? -1 : error.getHttpCode(),
                        "Workspace access verification failed (" + detail + "). Check FH_SERVER_ADDRESS, "
                                + "FH_HTTP_AUTH_KEY / FH_HTTP_AUTH_VALUE and the user's workspace membership."));
                return;
            }
            future.complete(null);
        });
        SdkCallbackBridge.await(future);
    }

    /**
     * 校验 SDK 连接目标是否在服务端配置允许范围内。
     *
     * <p>配置了 {@code FH_SERVER_ADDRESS} 时目标必须与之一致；未配置时仅允许本地默认地址
     * （localhost）。同时校验 WebSocket 通知地址与 HTTP 目标同 host，防止仅改写通知通道。
     *
     * @param serverAddress             目标 HTTP 地址
     * @param notificationServerAddress WebSocket 通知地址，可为 null
     * @param allowCustomTarget         true 表示本地 stdio 用户经 elicitation 确认后指定的目标，跳过配置白名单
     * @return 允许返回 true
     */
    private boolean isAllowedTarget(String serverAddress, String notificationServerAddress,
                                    boolean allowCustomTarget) {
        if (serverAddress == null || serverAddress.isBlank()) {
            log.error("SDK initialize rejected: server address is blank");
            return false;
        }
        if (!allowCustomTarget) {
            String configured = properties.getServer().getAddress();
            if (configured != null && !configured.isBlank()) {
                if (!normalizeBaseUrl(configured).equals(normalizeBaseUrl(serverAddress))) {
                    log.error("SDK initialize rejected: target '{}' is not in server-configured allowlist '{}'",
                            serverAddress, configured);
                    return false;
                }
            } else if (!DEFAULT_ALLOWED_HOST.equalsIgnoreCase(extractHost(serverAddress))) {
                log.error("SDK initialize rejected: target '{}' is not the default localhost address",
                        serverAddress);
                return false;
            }
        }

        if (notificationServerAddress != null && !notificationServerAddress.isBlank()) {
            String targetHost = extractHost(serverAddress);
            String notificationHost = extractHost(notificationServerAddress);
            if (targetHost == null || !targetHost.equalsIgnoreCase(notificationHost)) {
                log.error("SDK initialize rejected: notification target '{}' does not match server host '{}'",
                        notificationServerAddress, targetHost);
                return false;
            }
        }
        return true;
    }

    /**
     * 归一化基础 URL 用于白名单比较（去尾部斜杠，scheme/host 小写）。
     */
    private static String normalizeBaseUrl(String url) {
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        int schemeEnd = trimmed.indexOf("://");
        if (schemeEnd < 0) {
            return trimmed.toLowerCase(Locale.ROOT);
        }
        return trimmed.substring(0, schemeEnd + 3).toLowerCase(Locale.ROOT)
                + trimmed.substring(schemeEnd + 3).toLowerCase(Locale.ROOT);
    }

    /**
     * 提取地址中的 host；无法解析时返回 null。
     */
    private static String extractHost(String url) {
        try {
            String normalized = url.trim().contains("://") ? url.trim() : "http://" + url.trim();
            URI uri = new URI(normalized);
            return uri.getHost();
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private void initializeSdkCore(String serverAddress, int port, String notificationServerAddress) {
        FlightHubSdkConfig config = createSdkConfig(serverAddress, port, notificationServerAddress);

        FlightHubSdkErrorCode initResult = FlightHubSDK.initialize(config);
        if (initResult != FlightHubSdkErrorCode.SUCCESS
                && initResult != FlightHubSdkErrorCode.ERROR_ALREADY_INITIALIZED) {
            throw new IllegalStateException("SDK initialize failed: " + initResult);
        }
    }

    /**
     * 构建 SDK 初始化配置（含 TLS 校验透传）。
     *
     * <p>包级可见，便于单元测试断言配置内容，避免必须触发真实 SDK 初始化。
     *
     * @param serverAddress             服务器地址
     * @param port                      服务器端口
     * @param notificationServerAddress WebSocket 通知服务器地址
     * @return SDK 初始化配置
     */
    FlightHubSdkConfig createSdkConfig(String serverAddress, int port, String notificationServerAddress) {
        FlightHubSdkConfig config = new FlightHubSdkConfig();
        config.setAddress(serverAddress);
        config.setPort(String.valueOf(port));
        config.setLogLevel("INFO");
        configureTls(config);

        // 显式设置 WebSocket 通知服务器地址
        // SDK 原生层（notification_sever_address，注：typo 来自 SDK）需要一个完整 ws:// URL；
        // 若调用方未传入，SDK 不会自动从 address+port 推断——留空会导致 WebSocket 连接失败。
        if (notificationServerAddress != null && !notificationServerAddress.isBlank()) {
            config.setNotificationServerAddress(notificationServerAddress);
            log.info("WebSocket 通知地址: {}", notificationServerAddress);
        } else {
            log.warn("notification_server_address 未设置，SDK 将尝试自动推断（可能失败）");
        }
        return config;
    }

    /**
     * 透传 WSS 证书校验配置到 SDK。
     *
     * <p>语义与 skeleton 的 {@code RealSdkStarter#configureTls} 保持一致：
     * {@code verify-ssl} 未配置时按 {@code true} 处理（安全默认），
     * {@code ssl-ca-path} 为空则不设置、沿用 SDK 默认信任库。
     *
     * @param config SDK 配置
     */
    private void configureTls(FlightHubSdkConfig config) {
        Boolean configured = properties.getServer().getVerifySsl();
        boolean verifySsl = !Boolean.FALSE.equals(configured);
        String caPath = properties.getServer().getSslCaPath();
        boolean hasCaPath = caPath != null && !caPath.isBlank();

        config.setVerifySsl(verifySsl);
        if (hasCaPath) {
            config.setSslCaPath(caPath);
        }

        if (!verifySsl) {
            log.warn("SDK WSS 证书校验：已关闭（verify-ssl=false），仅建议用于内网私有化自签名部署{}",
                    hasCaPath ? "；ssl-ca-path 在校验关闭时不生效" : "");
        } else if (hasCaPath) {
            log.info("SDK WSS 证书校验：开启，CA 路径={}", caPath);
        } else {
            log.info("SDK WSS 证书校验：开启，使用 SDK 默认信任库");
        }
    }

    private void setAuthHeaders(String accessToken, String httpAuthKey, String httpAuthValue) {
        // HTTP 和 WebSocket 共用同一组网关鉴权 header（与 SDK demo 一致）
        List<HeaderKeyValue> gatewayHeaders = new ArrayList<>();
        if (accessToken != null && !accessToken.isBlank()) {
            HeaderKeyValue authHeader = new HeaderKeyValue();
            authHeader.setKey(AUTH_HEADER_KEY);
            authHeader.setValue(AUTH_BEARER_PREFIX + accessToken);
            gatewayHeaders.add(authHeader);
        }
        if (httpAuthKey != null && !httpAuthKey.isBlank()) {
            // 平台网关 isv-webhook-auth 插件协议：
            // 1. auth_keys header 声明哪些 header 携带鉴权信息
            // 2. 实际鉴权 header（如 user_id: 平台实际分配值）
            HeaderKeyValue authKeysHeader = new HeaderKeyValue();
            authKeysHeader.setKey(GATEWAY_AUTH_KEYS_HEADER);
            authKeysHeader.setValue(httpAuthKey);
            gatewayHeaders.add(authKeysHeader);

            HeaderKeyValue gatewayHeader = new HeaderKeyValue();
            gatewayHeader.setKey(httpAuthKey);
            gatewayHeader.setValue(httpAuthValue != null ? httpAuthValue : "");
            gatewayHeaders.add(gatewayHeader);
            log.info("SDK 网关鉴权 header 已设置：auth_keys={}, {}=***", httpAuthKey, httpAuthKey);
        }
        if (!gatewayHeaders.isEmpty()) {
            FlightHubSdkErrorCode wsResult = FlightHubSDK.setWebSocketAuthHeaders(gatewayHeaders);
            if (wsResult != FlightHubSdkErrorCode.SUCCESS) {
                throw new IllegalStateException("Setting WebSocket auth headers failed: " + wsResult);
            }
            FlightHubSdkErrorCode httpResult = FlightHubSDK.setHttpHeaders(gatewayHeaders);
            if (httpResult != FlightHubSdkErrorCode.SUCCESS) {
                throw new IllegalStateException("Setting HTTP auth headers failed: " + httpResult);
            }
            log.info("SDK 鉴权 header 已同步设置到 HTTP 和 WebSocket 通道");
        }
    }

    private void registerWorkspace(String workspaceUuid, String accessToken) {
        // 新版 SDK 移除了 registerWorkspaceToken / session 管理，直接通过 getWorkspaceInstance()
        // 获取全局默认 Workspace（SDK 内部通过配置文件或认证头自动绑定 workspace）。
        // workspaceUuid / accessToken 参数保留以便向后兼容调用方，不再传入 SDK。
        this.sdkSessionId = DEFAULT_SESSION_ID;

        // SDK Java manager 的默认 Workspace 缓存不会随 shutdown 清除，重建时必须取得新的原生实例。
        IWorkspace nativeWorkspace = FlightHubSdk.getWorkspaceInstance();
        if (nativeWorkspace == null) {
            // workspace 为 null 说明 SDK handshake 尚未完成或认证失败，
            // 不能报告成功——后续所有工具调用都会因 workspace == null 而失败并输出误导性错误。
            throw new IllegalStateException(
                    "getWorkspaceInstance() returned null；SDK handshake 未完成或认证失败，请检查 FH_SERVER_ADDRESS / FH_ACCESS_TOKEN 配置");
        }
        this.workspace = new Workspace(nativeWorkspace);
        log.info("Workspace instance obtained successfully");
    }

    /**
     * 记录 SDK 版本并校验与 MCP 期望版本是否匹配。
     * 仅输出日志告警，不抛异常（避免版本小升级导致启动失败）。
     */
    private void logAndValidateSdkVersion() {
        try {
            String sdkVersion = getSdkVersion();
            log.info("SDK version: {}", sdkVersion);
            if (sdkVersion != null && !sdkVersion.startsWith(EXPECTED_SDK_VERSION_PREFIX)) {
                log.error("SDK version mismatch! Expected {}.x, actual={}. MCP may behave unexpectedly.",
                        EXPECTED_SDK_VERSION_PREFIX.replace(".", ""), sdkVersion);
            }
        } catch (Exception e) {
            log.warn("Unable to retrieve SDK version: {}", e.getMessage());
        }
    }
}
