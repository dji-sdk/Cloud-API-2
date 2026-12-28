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

package com.dji.flighthub.mcp.tools.connect;

import com.dji.flighthub.mcp.config.FlightHubProperties;
import com.dji.flighthub.mcp.context.RequestContext;
import com.dji.flighthub.mcp.elicit.ClientBridgeHolder;
import com.dji.flighthub.mcp.elicit.ElicitResult;
import com.dji.flighthub.mcp.elicit.ElicitTestSupport;
import com.dji.flighthub.mcp.sdk.SdkService;
import com.dji.flighthub.mcp.session.SessionManager;
import com.dji.flighthub.mcp.transport.ClientRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Sinks;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * FhConnectTool 单元测试。
 * 覆盖重复连接检查、参数校验、Mock 模式初始化成功与 SDK 初始化失败，
 * 以及 session 自动绑定到 ClientRegistry 的行为。
 *
 * <p>access_token 和 workspace_uuid 不再由调用方传入，始终从环境变量/配置读取。
 * 如需测试不同 token/workspace 场景，修改 {@code properties.getAuth()} 即可。
 *
 * @author DJI FlightHub SDK Team
 */
class FhConnectToolTest {

    private static final String SERVER_ADDRESS = "https://test.flighthub.com";
    private static final String WORKSPACE_UUID = "ws-12345678-abcd";
    private static final String TEST_CLIENT_ID = "test-client-001";

    private FlightHubProperties properties;
    private SessionManager sessionManager;
    private SdkService sdkService;
    private ClientRegistry clientRegistry;
    private FhConnectTool connectTool;

    @BeforeEach
    void setUp() {
        properties = new FlightHubProperties();
        properties.getSecurity().setMaxLevel(3);
        properties.getServer().setAddress(null);
        properties.getServer().setPort(443);
        // access_token 和 workspace_uuid 由环境变量/配置注入，测试中预设到 properties
        properties.getAuth().setAccessToken("test-token");
        properties.getAuth().setWorkspaceUuid(WORKSPACE_UUID);

        sessionManager = new SessionManager(properties);
        clientRegistry = new ClientRegistry();

        sdkService = new SdkService() {
            @Override
            public boolean isMockMode() {
                return true;
            }
        };

        connectTool = new FhConnectTool(properties, sessionManager, sdkService, clientRegistry);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
        ClientBridgeHolder.clear();
    }

    /**
     * 构造一个探测恒定返回"可达"的 tool，用于隔离真实网络（非 mock SdkService 的用例）。
     */
    private FhConnectTool toolWithBackendReachable(SdkService sdk) {
        return new FhConnectTool(properties, sessionManager, sdk, clientRegistry) {
            @Override
            boolean isBackendReachable(String serverAddress, int port) {
                return true;
            }
        };
    }

    @Test
    void execute_shouldReturnErrorAndSkipSdkInit_whenBackendUnreachable() {
        // 后端不可达时不得初始化 SDK：SDK 一旦 initialized 为 true，后续重连会直接复用"假活"会话（HYAPP-214255）
        int[] initCalls = {0};
        SdkService realModeSdk = new SdkService() {
            @Override
            public boolean isMockMode() {
                return false;
            }

            @Override
            public synchronized long initialize(String serverAddress, int port, String accessToken,
                                                String workspaceUuid, String notificationServerAddress,
                                                String httpAuthKey, String httpAuthValue) {
                initCalls[0]++;
                return 1;
            }
        };
        FhConnectTool tool = new FhConnectTool(properties, sessionManager, realModeSdk, clientRegistry) {
            @Override
            boolean isBackendReachable(String serverAddress, int port) {
                return false;
            }
        };
        properties.getServer().setAddress(SERVER_ADDRESS);
        Map<String, Object> args = new HashMap<>();
        args.put("server_address", SERVER_ADDRESS);

        Map<String, Object> result = tool.execute(args);

        assertEquals(false, result.get("success"));
        String message = result.get("error_message").toString() + result.get("suggestion");
        assertTrue(message.contains("unreachable"));
        assertTrue(message.contains("FH_SERVER_ADDRESS"));
        assertEquals(0, initCalls[0]);
        assertFalse(sessionManager.hasActiveSession());
    }

    @Test
    void isBackendReachable_shouldReturnTrue_whenPortListening() throws IOException {
        try (ServerSocket server = new ServerSocket(0)) {
            assertTrue(connectTool.isBackendReachable("http://127.0.0.1", server.getLocalPort()));
        }
    }

    @Test
    void isBackendReachable_shouldReturnFalse_whenPortClosed() throws IOException {
        int closedPort;
        try (ServerSocket server = new ServerSocket(0)) {
            closedPort = server.getLocalPort();
        }
        assertFalse(connectTool.isBackendReachable("http://127.0.0.1", closedPort));
    }

    @Test
    void isBackendReachable_shouldPreferPortInAddress_whenAddressContainsPort() throws IOException {
        try (ServerSocket server = new ServerSocket(0)) {
            // port 参数故意给错，地址内的端口优先
            assertTrue(connectTool.isBackendReachable("http://127.0.0.1:" + server.getLocalPort(), 1));
        }
    }

    @Test
    void isBackendReachable_shouldReturnTrue_whenAddressUnparseable() {
        // 无法解析出 host 时不做拦截，交给 SDK 自行处理，避免误杀
        assertTrue(connectTool.isBackendReachable("http://", 30812));
        assertTrue(connectTool.isBackendReachable("ht tp://bad host", 30812));
    }

    @Test
    void getToolDefinition_shouldReturnCorrectName() {
        Map<String, Object> def = connectTool.getToolDefinition();

        assertEquals("fh_connect", def.get("name"));
        assertNotNull(def.get("description"));
        assertNotNull(def.get("inputSchema"));
    }

    @Test
    void execute_shouldReturnError_whenAlreadyConnected() {
        // 先创建一个 session
        sessionManager.createSession(WORKSPACE_UUID, "ExistingWorkspace");

        Map<String, Object> args = new HashMap<>();
        args.put("server_address", SERVER_ADDRESS);

        Map<String, Object> result = connectTool.execute(args);

        assertEquals(false, result.get("success"));
        assertTrue(result.get("error_message").toString().contains("Already connected"));
    }

    @Test
    void execute_shouldUseDefaultAddress_whenServerAddressMissing() {
        // 不提供 server_address，且 properties 中也为 null → 使用默认地址连接
        Map<String, Object> result = connectTool.execute(Map.of());

        // Mock 模式下默认地址也能连接成功
        assertEquals(true, result.get("success"));
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) result.get("data");
        assertEquals(FhConnectTool.DEFAULT_SERVER_ADDRESS, data.get("server_address"));
    }

    @Test
    void execute_shouldUseDefaultAddress_whenServerAddressBlank() {
        Map<String, Object> args = new HashMap<>();
        args.put("server_address", "   ");

        Map<String, Object> result = connectTool.execute(args);

        // Mock 模式下默认地址也能连接成功
        assertEquals(true, result.get("success"));
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) result.get("data");
        assertEquals(FhConnectTool.DEFAULT_SERVER_ADDRESS, data.get("server_address"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void execute_shouldWarnAboutLocalhostFallback_whenUsingDefaultAddress() {
        // 回退到默认 localhost:30812 时，SDK 可能"假连接成功"，必须在响应里提示配置缺失（HYAPP-214255）
        properties.getServer().setAddress(FhConnectTool.DEFAULT_SERVER_ADDRESS);
        properties.getServer().setPort(FhConnectTool.DEFAULT_PORT);

        Map<String, Object> result = connectTool.execute(Map.of());

        assertEquals(true, result.get("success"));
        Map<String, Object> data = (Map<String, Object>) result.get("data");
        assertNotNull(data.get("warning"));
        String warning = data.get("warning").toString();
        assertTrue(warning.contains("localhost"));
        assertTrue(warning.contains("FH_SERVER_ADDRESS"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void execute_shouldNotWarn_whenServerAddressExplicit() {
        properties.getServer().setAddress(SERVER_ADDRESS);
        properties.getServer().setPort(443);

        Map<String, Object> result = connectTool.execute(Map.of());

        assertEquals(true, result.get("success"));
        Map<String, Object> data = (Map<String, Object>) result.get("data");
        assertFalse(data.containsKey("warning"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void execute_shouldIgnoreConnectionArgs_andUseServerConfig() {
        properties.getServer().setAddress(SERVER_ADDRESS);
        properties.getServer().setPort(443);

        Map<String, Object> args = new HashMap<>();
        args.put("server_address", "http://127.0.0.2");
        args.put("port", 18102);
        args.put("notification_server_address", "ws://127.0.0.2:18102/ws");

        Map<String, Object> result = connectTool.execute(args);

        assertEquals(true, result.get("success"));
        Map<String, Object> data = (Map<String, Object>) result.get("data");
        assertEquals(SERVER_ADDRESS, data.get("server_address"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void execute_shouldSucceed_whenMockMode() {
        properties.getServer().setAddress(SERVER_ADDRESS);
        properties.getServer().setPort(443);
        // access_token 和 workspace_uuid 来自 properties（setUp 已配置），无需在 args 传入
        Map<String, Object> args = new HashMap<>();
        args.put("server_address", SERVER_ADDRESS);
        args.put("port", 443);

        Map<String, Object> result = connectTool.execute(args);

        assertEquals(true, result.get("success"));
        assertNotNull(result.get("message"));
        assertTrue(result.get("message").toString().contains("Successfully connected"));

        Map<String, Object> data = (Map<String, Object>) result.get("data");
        assertNotNull(data);
        assertNotNull(data.get("session_id"));
        assertEquals(SERVER_ADDRESS, data.get("server_address"));
        assertEquals("ready", data.get("status"));
        assertEquals("L3", data.get("max_security_level"));
        // workspace_uuid 来自 properties，不是 args
        assertEquals(WORKSPACE_UUID, data.get("workspace_uuid"));

        // 验证 session 确实被创建
        assertTrue(sessionManager.hasActiveSession());
    }

    @Test
    void execute_shouldReturnError_whenSdkInitFails() {
        // 使用一个总是失败的 SdkService
        SdkService failingSdk = new SdkService() {
            @Override
            public boolean isMockMode() {
                return false;
            }

            @Override
            public synchronized long initialize(String serverAddress, int port, String accessToken,
                                                String workspaceUuid, String notificationServerAddress) {
                return -1;
            }

            @Override
            public synchronized long initialize(String serverAddress, int port, String accessToken,
                                                String workspaceUuid, String notificationServerAddress,
                                                String httpAuthKey, String httpAuthValue) {
                return -1;
            }
        };

        FhConnectTool failTool = toolWithBackendReachable(failingSdk);

        properties.getServer().setAddress(SERVER_ADDRESS);
        Map<String, Object> args = new HashMap<>();
        args.put("server_address", SERVER_ADDRESS);

        Map<String, Object> result = failTool.execute(args);

        assertEquals(false, result.get("success"));
        assertTrue(result.get("error_message").toString().contains("Connection failed"));
        assertTrue(result.get("suggestion").toString().contains("FH_HTTP_AUTH_VALUE"));
        assertTrue(result.get("suggestion").toString().contains("workspace membership"));
        // session 不应被创建
        assertFalse(sessionManager.hasActiveSession());
    }

    @Test
    void execute_shouldReturnError_whenSdkThrowsException() {
        // SDK 抛出异常的场景
        SdkService throwingSdk = new SdkService() {
            @Override
            public boolean isMockMode() {
                return false;
            }

            @Override
            public synchronized long initialize(String serverAddress, int port, String accessToken,
                                                String workspaceUuid, String notificationServerAddress) {
                throw new RuntimeException("JNI native load failure");
            }

            @Override
            public synchronized long initialize(String serverAddress, int port, String accessToken,
                                                String workspaceUuid, String notificationServerAddress,
                                                String httpAuthKey, String httpAuthValue) {
                throw new RuntimeException("JNI native load failure");
            }
        };

        FhConnectTool failTool = toolWithBackendReachable(throwingSdk);

        properties.getServer().setAddress(SERVER_ADDRESS);
        Map<String, Object> args = new HashMap<>();
        args.put("server_address", SERVER_ADDRESS);

        Map<String, Object> result = failTool.execute(args);

        assertEquals(false, result.get("success"));
        assertTrue(result.get("error_message").toString().contains("Connection failed"));
    }

    // ==================== Session 绑定到 ClientRegistry ====================

    @Test
    @SuppressWarnings("unchecked")
    void execute_shouldBindSessionToClient_whenConnectSucceeds() {
        // 注册客户端并设置 RequestContext（模拟 SSE 传输层设置）
        Sinks.Many<ServerSentEvent<String>> sink = Sinks.many().unicast().onBackpressureBuffer();
        clientRegistry.register(TEST_CLIENT_ID, sink);
        RequestContext.set(1, "fh_connect", TEST_CLIENT_ID);

        Map<String, Object> args = new HashMap<>();
        args.put("server_address", SERVER_ADDRESS);

        Map<String, Object> result = connectTool.execute(args);

        assertEquals(true, result.get("success"));

        // 验证 session 已绑定到 ClientRegistry
        ClientRegistry.ClientEntry entry = clientRegistry.getClient(TEST_CLIENT_ID);
        assertNotNull(entry);
        Map<String, Object> data = (Map<String, Object>) result.get("data");
        assertEquals(data.get("session_id"), entry.getSessionId(),
                "Session should be bound to client in ClientRegistry after fh_connect success");
    }

    @Test
    void execute_shouldNotBindSession_whenNoRequestContext() {
        // 无 RequestContext（如测试环境直接调用）— 不应抛异常
        Map<String, Object> args = new HashMap<>();
        args.put("server_address", SERVER_ADDRESS);

        Map<String, Object> result = connectTool.execute(args);

        // 连接本身应成功
        assertEquals(true, result.get("success"));
        // 但 ClientRegistry 中无绑定（因为没有 RequestContext）
        assertEquals(0, clientRegistry.getActiveClientCount());
    }

    @Test
    void execute_shouldNotBindSession_whenConnectFails() {
        // 使用总是失败的 SdkService 来模拟连接失败
        SdkService failingSdk = new SdkService() {
            @Override
            public boolean isMockMode() {
                return false;
            }

            @Override
            public synchronized long initialize(String serverAddress, int port, String accessToken,
                                                String workspaceUuid, String notificationServerAddress) {
                throw new RuntimeException("Simulated connection failure");
            }

            @Override
            public synchronized long initialize(String serverAddress, int port, String accessToken,
                                                String workspaceUuid, String notificationServerAddress,
                                                String httpAuthKey, String httpAuthValue) {
                throw new RuntimeException("Simulated connection failure");
            }
        };
        FhConnectTool failingTool = toolWithBackendReachable(failingSdk);

        // 注册客户端并设置 RequestContext
        Sinks.Many<ServerSentEvent<String>> sink = Sinks.many().unicast().onBackpressureBuffer();
        clientRegistry.register(TEST_CLIENT_ID, sink);
        RequestContext.set(1, "fh_connect", TEST_CLIENT_ID);

        // 使用显式地址（非默认），避免触发 elicitation 分支
        properties.getServer().setAddress(SERVER_ADDRESS);
        Map<String, Object> args = new HashMap<>();
        args.put("server_address", SERVER_ADDRESS);
        Map<String, Object> result = failingTool.execute(args);

        assertEquals(false, result.get("success"));

        // session 不应绑定
        ClientRegistry.ClientEntry entry = clientRegistry.getClient(TEST_CLIENT_ID);
        assertNotNull(entry);
        assertNull(entry.getSessionId(),
                "Session should NOT be bound when fh_connect fails");
    }

    @Test
    @SuppressWarnings("unchecked")
    void execute_shouldRetryWithElicitedAddress_whenLocalStdioAndDefaultAddressFails() {
        int[] trustedCalls = {0};
        String[] trustedAddress = {null};
        SdkService sdk = new SdkService() {
            @Override
            public boolean isMockMode() {
                return false;
            }

            @Override
            public synchronized long initialize(String serverAddress, int port, String accessToken,
                                                String workspaceUuid, String notificationServerAddress,
                                                String httpAuthKey, String httpAuthValue) {
                return -1;
            }

            @Override
            public synchronized long initializeTrustedLocalTarget(String serverAddress, int port, String accessToken,
                                                                 String workspaceUuid, String notificationServerAddress,
                                                                 String httpAuthKey, String httpAuthValue) {
                trustedCalls[0]++;
                trustedAddress[0] = serverAddress;
                return 1;
            }
        };
        FhConnectTool tool = toolWithBackendReachable(sdk);
        RequestContext.set(1, "fh_connect", SessionManager.STDIO_CLIENT_ID);
        ClientBridgeHolder.set(ElicitTestSupport.fakeBridge(
                ElicitResult.accept(Map.of("server_address", "http://192.168.1.100", "port", 30812))));

        Map<String, Object> result = tool.execute(Map.of());

        assertEquals(true, result.get("success"));
        Map<String, Object> data = (Map<String, Object>) result.get("data");
        assertEquals("http://192.168.1.100", data.get("server_address"));
        assertEquals(1, trustedCalls[0]);
        assertEquals("http://192.168.1.100", trustedAddress[0]);
    }

    @Test
    void execute_shouldNotElicit_whenSseClientAndDefaultAddressFails() {
        int[] trustedCalls = {0};
        SdkService sdk = new SdkService() {
            @Override
            public boolean isMockMode() {
                return false;
            }

            @Override
            public synchronized long initialize(String serverAddress, int port, String accessToken,
                                                String workspaceUuid, String notificationServerAddress,
                                                String httpAuthKey, String httpAuthValue) {
                return -1;
            }

            @Override
            public synchronized long initializeTrustedLocalTarget(String serverAddress, int port, String accessToken,
                                                                 String workspaceUuid, String notificationServerAddress,
                                                                 String httpAuthKey, String httpAuthValue) {
                trustedCalls[0]++;
                return 1;
            }
        };
        FhConnectTool tool = toolWithBackendReachable(sdk);
        RequestContext.set(1, "fh_connect", TEST_CLIENT_ID);
        ClientBridgeHolder.set(ElicitTestSupport.fakeBridge(
                ElicitResult.accept(Map.of("server_address", "http://192.168.1.100", "port", 30812))));

        Map<String, Object> result = tool.execute(Map.of());

        assertEquals(false, result.get("success"));
        assertEquals(0, trustedCalls[0]);
    }
}
