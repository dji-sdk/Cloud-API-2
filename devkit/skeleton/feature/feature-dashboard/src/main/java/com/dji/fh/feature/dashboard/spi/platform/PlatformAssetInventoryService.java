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

package com.dji.fh.feature.dashboard.spi.platform;

import com.dji.fh.feature.dashboard.spi.AssetInventoryService;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.time.Duration;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 直接读取平台完整设备库，不缓存且不回退到 SDK 遥测拓扑。
 *
 * @author DJI DevKit Team
 */
public final class PlatformAssetInventoryService implements AssetInventoryService {

    private static final Logger LOG = LoggerFactory.getLogger(PlatformAssetInventoryService.class);
    private static final String DEVICES_PATH = "/gateway/device/api/v1/manager/devices";
    private static final String AUTH_KEYS = "auth_keys";
    private static final int HTTP_OK = 200;
    private static final int PAGE_SIZE = 200;
    private static final int MAX_PAGES = 100;
    private static final int MAX_PORT = 65535;
    private static final int MAX_ASSOCIATION_DEPTH = 32;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration INVENTORY_TIMEOUT = Duration.ofSeconds(30);
    private static final List<Integer> DOMAINS = List.of(3, 0);
    private static final List<String> ASSOCIATIONS = List.of("associate_drone_device_info",
            "associate_relay_device_info", "associate_dock_device_info", "associate_power_device_info");

    private final DashboardInventoryProperties properties;
    private HttpClient httpClient;
    private final ObjectMapper mapper;
    private final ObjectReader reader;

    /**
     * 使用默认 JSON 编解码器创建设备库服务；首次请求时初始化安全 TLS 客户端，不阻断应用启动。
     *
     * @param properties 网关配置
     */
    public PlatformAssetInventoryService(final DashboardInventoryProperties properties) {
        this(properties, null, new ObjectMapper());
    }

    /** 测试注入 HTTP 客户端，不访问网络或 JNI。 */
    PlatformAssetInventoryService(final DashboardInventoryProperties properties, final HttpClient httpClient,
                                  final ObjectMapper mapper) {
        this.properties = properties;
        this.httpClient = httpClient;
        this.mapper = mapper;
        this.reader = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
    }

    /**
     * 读取两个 domain 的全部分页，并按 SN 合并根设备与关联设备。
     *
     * @return 不可变的完整设备库快照
     * @throws ResponseStatusException 配置无效时返回 503，读取或完整性校验失败时返回 502
     */
    @Override
    public List<AssetDevice> listDevices() {
        long deadline = System.nanoTime() + INVENTORY_TIMEOUT.toNanos();
        Map<String, AssetDevice> roots = new LinkedHashMap<>();
        Map<String, AssetDevice> associated = new LinkedHashMap<>();
        try {
            for (int domain : DOMAINS) {
                readDomain(domain, deadline, roots, associated);
            }
            // 根设备状态比关联缓存权威；domain 0 最后读取，覆盖关联 drone 的旧状态。
            associated.putAll(roots);
            remainingTime(deadline);
            return List.copyOf(associated.values());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw failure(HttpStatus.BAD_GATEWAY, "inventory request interrupted");
        } catch (IOException e) {
            // 原始异常可能包含 URL、凭据或响应片段，不记录堆栈，也不挂载为 cause。
            throw failure(HttpStatus.BAD_GATEWAY, "inventory transport or JSON failure");
        }
    }

    private void readDomain(final int domain, final long deadline, final Map<String, AssetDevice> roots,
                            final Map<String, AssetDevice> associated) throws IOException, InterruptedException {
        Set<String> rootSns = new HashSet<>();
        int total = -1;
        for (int page = 1; page <= MAX_PAGES; page++) {
            JsonNode data = fetchPage(domain, page, deadline);
            JsonNode pagination = data.path("pagination");
            int reportedTotal = nonnegativeInteger(pagination.path("total"));
            if (nonnegativeInteger(pagination.path("page_num")) != page
                    || nonnegativeInteger(pagination.path("page_size")) != PAGE_SIZE
                    || reportedTotal > PAGE_SIZE * MAX_PAGES || (total >= 0 && total != reportedTotal)) {
                throw failure(HttpStatus.BAD_GATEWAY, "inventory pagination mismatch");
            }
            total = reportedTotal;
            JsonNode list = data.path("list");
            int expectedSize = Math.min(PAGE_SIZE, total - (page - 1) * PAGE_SIZE);
            if (!list.isArray() || list.size() != expectedSize) {
                throw failure(HttpStatus.BAD_GATEWAY, "inventory page incomplete");
            }
            for (JsonNode node : list) {
                AssetDevice device = parseDevice(node);
                // 平台按在线时间动态排序，跨页重复意味着可能漏设备，不能仅去重后返回。
                if (!rootSns.add(device.sn())) {
                    throw failure(HttpStatus.BAD_GATEWAY, "inventory duplicate root");
                }
                roots.put(device.sn(), device);
                readAssociations(node, associated, 0);
            }
            if (rootSns.size() == total) {
                return;
            }
        }
        throw failure(HttpStatus.BAD_GATEWAY, "inventory page limit exceeded");
    }

    private JsonNode fetchPage(final int domain, final int page, final long deadline)
            throws IOException, InterruptedException {
        String body = mapper.writeValueAsString(Map.of("page_num", page, "page_size", PAGE_SIZE,
                "device_model_domain", domain));
        HttpRequest request = buildRequest(body, remainingTime(deadline));
        HttpResponse<String> response = send(request);
        remainingTime(deadline);
        if (response.statusCode() != HTTP_OK) {
            throw failure(HttpStatus.BAD_GATEWAY, "inventory HTTP failure");
        }
        if (response.body() == null) {
            throw failure(HttpStatus.BAD_GATEWAY, "inventory response missing");
        }
        JsonNode root = reader.readTree(response.body());
        if (root == null || !root.isObject()) {
            throw failure(HttpStatus.BAD_GATEWAY, "inventory response invalid");
        }
        JsonNode code = root.path("code");
        if (!code.isNumber() || code.decimalValue().compareTo(BigDecimal.ZERO) != 0) {
            throw failure(HttpStatus.BAD_GATEWAY, "inventory business failure");
        }
        JsonNode data = root.path("data");
        if (!data.isObject() || !data.path("pagination").isObject()) {
            throw failure(HttpStatus.BAD_GATEWAY, "inventory schema invalid");
        }
        return data;
    }

    private HttpResponse<String> send(final HttpRequest request) throws IOException, InterruptedException {
        CompletableFuture<HttpResponse<String>> exchange =
                getHttpClient().sendAsync(request, HttpResponse.BodyHandlers.ofString());
        try {
            // Java 17 请求超时不保证覆盖完整响应体接收，额外限制整个 exchange 的等待时间。
            return exchange.get(request.timeout().orElse(REQUEST_TIMEOUT).toNanos(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            exchange.cancel(true);
            throw e;
        } catch (ExecutionException | TimeoutException | CancellationException e) {
            exchange.cancel(true);
            throw new IOException("inventory exchange failed");
        }
    }

    private HttpRequest buildRequest(final String body, final Duration timeout) {
        try {
            int port = Integer.parseInt(properties.port());
            if (properties.address().isBlank() || port <= 0 || port > MAX_PORT
                    || properties.authHeaderKey().isEmpty() != properties.authHeaderValue().isEmpty()
                    || AUTH_KEYS.equalsIgnoreCase(properties.authHeaderKey())
                    || "Content-Type".equalsIgnoreCase(properties.authHeaderKey())) {
                throw failure(HttpStatus.SERVICE_UNAVAILABLE, "inventory configuration invalid");
            }
            URI uri = new URI("https", null, properties.address(), port, DEVICES_PATH, null, null);
            if (uri.getHost() == null || uri.getPort() != port || !DEVICES_PATH.equals(uri.getRawPath())
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                throw failure(HttpStatus.SERVICE_UNAVAILABLE, "inventory configuration invalid");
            }
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(timeout)
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
            if (!properties.authHeaderKey().isEmpty()) {
                builder.header(AUTH_KEYS, properties.authHeaderKey());
                builder.header(properties.authHeaderKey(), properties.authHeaderValue());
            }
            return builder.build();
        } catch (IllegalArgumentException | URISyntaxException e) {
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "inventory configuration invalid");
        }
    }

    private static AssetDevice parseDevice(final JsonNode node) {
        JsonNode sn = node.path("device_sn");
        JsonNode deviceClass = node.path("device_model").path("class");
        JsonNode online = node.path("device_online_status");
        if (!node.isObject() || !sn.isTextual() || sn.textValue().isBlank()
                || !deviceClass.isTextual() || deviceClass.textValue().isBlank() || !online.isBoolean()) {
            throw failure(HttpStatus.BAD_GATEWAY, "inventory device invalid");
        }
        return new AssetDevice(sn.textValue().trim(), deviceClass.textValue().trim(), online.booleanValue());
    }

    private static void readAssociations(final JsonNode node, final Map<String, AssetDevice> associated,
                                         final int depth) {
        if (depth > MAX_ASSOCIATION_DEPTH) {
            throw failure(HttpStatus.BAD_GATEWAY, "inventory association limit exceeded");
        }
        for (String field : ASSOCIATIONS) {
            JsonNode child = node.path(field);
            if (!child.isMissingNode() && !child.isNull()) {
                AssetDevice device = parseDevice(child);
                associated.putIfAbsent(device.sn(), device);
                readAssociations(child, associated, depth + 1);
            }
        }
    }

    private static int nonnegativeInteger(final JsonNode node) {
        if (!node.isIntegralNumber() || !node.canConvertToInt() || node.intValue() < 0) {
            throw failure(HttpStatus.BAD_GATEWAY, "inventory pagination invalid");
        }
        return node.intValue();
    }

    private static Duration remainingTime(final long deadline) {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) {
            throw failure(HttpStatus.BAD_GATEWAY, "inventory deadline exceeded");
        }
        return Duration.ofNanos(Math.min(remaining, REQUEST_TIMEOUT.toNanos()));
    }

    private static ResponseStatusException failure(final HttpStatus status, final String reason) {
        LOG.warn("平台设备库查询失败: {}", reason);
        return new ResponseStatusException(status, reason);
    }

    /** 仅成功初始化后保留客户端；失败只影响当前请求，修复 CA 文件后可重试。 */
    private synchronized HttpClient getHttpClient() {
        if (httpClient == null) {
            httpClient = buildHttpClient(properties);
        }
        return httpClient;
    }

    private static HttpClient buildHttpClient(final DashboardInventoryProperties properties) {
        HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER);
        if (!properties.trustedCertPath().isEmpty()) {
            builder.sslContext(createSslContext(properties.trustedCertPath()));
        }
        return builder.build();
    }

    /** 保留 JVM 正常信任库并追加显式 CA，不禁用证书链和主机名校验。 */
    private static SSLContext createSslContext(final String path) {
        try (InputStream input = Files.newInputStream(Path.of(path))) {
            Collection<? extends Certificate> certificates =
                    CertificateFactory.getInstance("X.509").generateCertificates(input);
            if (certificates.isEmpty()) {
                throw failure(HttpStatus.SERVICE_UNAVAILABLE, "inventory TLS configuration invalid");
            }
            KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
            store.load(null, null);
            TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            factory.init((KeyStore) null);
            int index = 0;
            for (TrustManager manager : factory.getTrustManagers()) {
                if (manager instanceof X509TrustManager x509) {
                    for (Certificate certificate : x509.getAcceptedIssuers()) {
                        store.setCertificateEntry("default-" + index++, certificate);
                    }
                }
            }
            for (Certificate certificate : certificates) {
                store.setCertificateEntry("inventory-" + index++, certificate);
            }
            factory.init(store);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, factory.getTrustManagers(), null);
            return context;
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "inventory TLS configuration invalid");
        }
    }
}
