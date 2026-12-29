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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.dji.fh.feature.dashboard.spi.AssetInventoryService.AssetDevice;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Flow;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

/**
 * 平台设备库请求、严格分页、关联设备、脱敏失败和 TLS 配置测试，不访问网络或 JNI。
 *
 * @author DJI DevKit Team
 */
class PlatformAssetInventoryServiceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PRIVATE_MARKER = "private-test-marker";
    private static final DashboardInventoryProperties PROPERTIES = new DashboardInventoryProperties(
            "gateway.example", "8443", "user_id", PRIVATE_MARKER, "");
    private final Deque<HttpResponse<String>> responses = new ArrayDeque<>();
    private final List<HttpRequest> requests = new ArrayList<>();
    private HttpClient httpClient;
    private PlatformAssetInventoryService service;

    @BeforeEach
    void setUp() throws Exception {
        httpClient = mock(HttpClient.class);
        service = new PlatformAssetInventoryService(PROPERTIES, httpClient, MAPPER);
        doAnswer(invocation -> {
            requests.add(invocation.getArgument(0));
            return CompletableFuture.completedFuture(responses.removeFirst());
        }).when(httpClient).sendAsync(any(HttpRequest.class), any());
    }

    @Test
    void listDevices_shouldSendExactRequests_whenBothDomainsEmpty() throws Exception {
        enqueue(page(1, 0));
        enqueue(page(1, 0));
        assertThat(service.listDevices()).isEmpty();
        assertThat(requests).hasSize(2);
        for (int index = 0; index < requests.size(); index++) {
            HttpRequest request = requests.get(index);
            assertThat(request.uri().toString())
                    .isEqualTo("https://gateway.example:8443/gateway/device/api/v1/manager/devices");
            assertThat(request.method()).isEqualTo("POST");
            assertThat(request.headers().map()).hasSize(3);
            assertThat(request.headers().firstValue("auth_keys")).contains("user_id");
            assertThat(request.headers().firstValue("user_id")).contains(PRIVATE_MARKER);
            assertThat(request.headers().firstValue("Authorization")).isEmpty();
            assertThat(request.headers().firstValue("Content-Type")).contains("application/json");
            assertThat(request.timeout().orElseThrow()).isPositive().isLessThanOrEqualTo(Duration.ofSeconds(15));
            assertThat(requestBody(request)).isEqualTo(MAPPER.readTree("{\"page_num\":1,\"page_size\":200,"
                    + "\"device_model_domain\":" + (index == 0 ? 3 : 0) + "}"));
        }
    }

    @Test
    void listDevices_shouldFlattenAndDeduplicate_whenRootsAndChildrenOverlap() throws Exception {
        ObjectNode dock = device("dock", "airport", true);
        ObjectNode cachedDrone = device("drone", "drone", false);
        cachedDrone.set("associate_relay_device_info", device("relay", "relay", true));
        dock.set("associate_drone_device_info", cachedDrone);
        dock.set("associate_power_device_info", device("power", "power", false));
        ObjectNode station = device("station", "base_station", false);
        station.set("associate_drone_device_info", cachedDrone.deepCopy());
        station.set("associate_dock_device_info", device("dock", "airport", false));
        ObjectNode rootDrone = device("drone", "drone", true);
        rootDrone.set("associate_dock_device_info", device("another-dock", "dock", true));
        // 后续根设备携带旧关联状态，也不能覆盖已读取的 domain 0 根设备。
        ObjectNode otherDrone = device("other-drone", "drone", false);
        otherDrone.set("associate_drone_device_info", cachedDrone);
        enqueue(page(1, 2, dock, station));
        enqueue(page(1, 2, rootDrone, otherDrone));

        List<AssetDevice> result = service.listDevices();
        assertThat(result).containsExactlyInAnyOrder(new AssetDevice("dock", "airport", true),
                new AssetDevice("station", "base_station", false), new AssetDevice("drone", "drone", true),
                new AssetDevice("relay", "relay", true), new AssetDevice("power", "power", false),
                new AssetDevice("another-dock", "dock", true), new AssetDevice("other-drone", "drone", false));
        assertThatThrownBy(() -> result.clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void listDevices_shouldReadAllPages_whenEachDomainHasMultiplePages() throws Exception {
        enqueue(page(1, 201, devices("dock-", "dock", 0, 200)));
        enqueue(page(2, 201, device("dock-200", "dock", true)));
        enqueue(page(1, 202, devices("drone-", "drone", 0, 200)));
        enqueue(page(2, 202, devices("drone-", "drone", 200, 202)));
        assertThat(service.listDevices()).hasSize(403);
        assertThat(requests).hasSize(4);
        assertThat(requestBody(requests.get(1)).path("page_num").intValue()).isEqualTo(2);
        assertThat(requestBody(requests.get(2)).path("page_num").intValue()).isEqualTo(1);
        assertThat(requestBody(requests.get(3)).path("device_model_domain").intValue()).isZero();
    }

    @Test
    void listDevices_shouldCountRootsPerDomain_whenSameSnOccursInBothDomains() {
        enqueue(page(1, 1, device("same", "drone", false)));
        enqueue(page(1, 1, device("same", "drone", true)));
        assertThat(service.listDevices()).containsExactly(new AssetDevice("same", "drone", true));
    }

    @Test
    void listDevices_shouldStopAtTotal_whenLastPageIsFull() {
        enqueue(page(1, 200, devices("dock-", "dock", 0, 200)));
        enqueue(page(1, 0));
        assertThat(service.listDevices()).hasSize(200);
        assertThat(requests).hasSize(2);
    }

    @Test
    void listDevices_shouldAcceptNumericZero_whenCodeIsDecimal() {
        responses.add(response(200, page(1, 0).toString().replace("\"code\":0", "\"code\":0.0")));
        enqueue(page(1, 0));
        assertThat(service.listDevices()).isEmpty();
    }

    @Test
    void listDevices_shouldFail_whenReorderingCreatesCrossPageOverlap() {
        enqueue(page(1, 201, devices("dock-", "dock", 0, 200)));
        enqueue(page(2, 201, device("dock-0", "dock", true)));
        assertFailure(HttpStatus.BAD_GATEWAY);
        assertThat(requests).hasSize(2);
    }

    @Test
    void listDevices_shouldFail_whenDuplicateRootsWithinPage() {
        enqueue(page(1, 2, device("same", "dock", true), device("same", "dock", false)));
        assertFailure(HttpStatus.BAD_GATEWAY);
    }

    @Test
    void listDevices_shouldNotCountChildrenAsRoots_whenSecondPageIncomplete() {
        ObjectNode[] roots = devices("dock-", "dock", 0, 200);
        roots[0].set("associate_drone_device_info", device("associated", "drone", true));
        enqueue(page(1, 201, roots));
        enqueue(page(2, 201));
        assertFailure(HttpStatus.BAD_GATEWAY);
        assertThat(requests).hasSize(2);
    }

    @Test
    void listDevices_shouldNotReturnFirstDomain_whenSecondDomainFails() {
        enqueue(page(1, 1, device("dock", "dock", true)));
        responses.add(response(503, PRIVATE_MARKER));
        assertFailure(HttpStatus.BAD_GATEWAY);
    }

    @Test
    void listDevices_shouldFail_whenTotalChangesBetweenPages() {
        enqueue(page(1, 201, devices("dock-", "dock", 0, 200)));
        enqueue(page(2, 200));
        assertFailure(HttpStatus.BAD_GATEWAY);
    }

    @Test
    void listDevices_shouldFailFast_whenPageBoundExceeded() {
        enqueue(page(1, 20001, devices("dock-", "dock", 0, 200)));
        assertFailure(HttpStatus.BAD_GATEWAY);
        assertThat(requests).hasSize(1);
    }

    @ParameterizedTest
    @MethodSource("invalidSchemas")
    void listDevices_shouldFail_whenSchemaInvalid(final String body) {
        responses.add(response(200, body));
        assertFailure(HttpStatus.BAD_GATEWAY);
    }

    private static Stream<String> invalidSchemas() {
        List<String> cases = new ArrayList<>(List.of("", "null", "[]", "{", "{}",
                "{\"code\":\"0\"}", "{\"code\":true}", "{\"code\":1}", "{\"code\":0.1}",
                "{\"code\":0,\"data\":null}", "{\"code\":0,\"data\":{}}",
                page(1, 0).toString().replace("\"code\":0", "\"code\":1e-999")));
        ObjectNode valid = page(1, 0);
        cases.add(valid + " {}");
        cases.add(valid.toString().replace("\"code\":0", "\"code\":1,\"code\":0"));
        for (String field : List.of("page_num", "page_size", "total")) {
            for (JsonNode value : List.of(MAPPER.nullNode(), MAPPER.getNodeFactory().textNode("0"),
                    MAPPER.getNodeFactory().numberNode(-1), MAPPER.getNodeFactory().numberNode(0.5),
                    MAPPER.getNodeFactory().numberNode(Long.MAX_VALUE))) {
                ObjectNode invalid = valid.deepCopy();
                ((ObjectNode) invalid.path("data").path("pagination")).set(field, value);
                cases.add(invalid.toString());
            }
            ObjectNode missing = valid.deepCopy();
            ((ObjectNode) missing.path("data").path("pagination")).remove(field);
            cases.add(missing.toString());
        }
        cases.add(valid.toString().replace("\"page_num\":1", "\"page_num\":2"));
        cases.add(valid.toString().replace("\"page_size\":200", "\"page_size\":100"));
        for (JsonNode value : List.of(MAPPER.nullNode(), MAPPER.createObjectNode(), MAPPER.getNodeFactory().textNode("x"))) {
            ObjectNode invalid = valid.deepCopy();
            ((ObjectNode) invalid.path("data")).set("list", value);
            cases.add(invalid.toString());
        }
        ObjectNode missingList = valid.deepCopy();
        ((ObjectNode) missingList.path("data")).remove("list");
        cases.add(missingList.toString());
        cases.add(page(1, 0, device("unexpected", "dock", true)).toString());
        return cases.stream();
    }

    @ParameterizedTest
    @MethodSource("invalidDevices")
    void listDevices_shouldFailForRootsAndChildren_whenDeviceInvalid(final JsonNode invalid) {
        enqueue(page(1, 1, invalid));
        assertFailure(HttpStatus.BAD_GATEWAY);
        ObjectNode parent = device("dock", "dock", true);
        parent.set("associate_drone_device_info", invalid);
        enqueue(page(1, 1, parent));
        assertFailure(HttpStatus.BAD_GATEWAY);
    }

    private static Stream<JsonNode> invalidDevices() {
        List<JsonNode> cases = new ArrayList<>(List.of(MAPPER.createArrayNode(), MAPPER.getNodeFactory().textNode("x")));
        ObjectNode valid = device("sn", "drone", true);
        for (String field : List.of("device_sn", "device_model", "device_online_status")) {
            ObjectNode missing = valid.deepCopy();
            missing.remove(field);
            cases.add(missing);
            for (JsonNode value : List.of(MAPPER.nullNode(), MAPPER.getNodeFactory().textNode(" "),
                    MAPPER.getNodeFactory().numberNode(0))) {
                ObjectNode invalid = valid.deepCopy();
                invalid.set(field, value);
                cases.add(invalid);
            }
        }
        for (JsonNode value : List.of(MAPPER.nullNode(), MAPPER.getNodeFactory().textNode(""),
                MAPPER.getNodeFactory().booleanNode(true))) {
            ObjectNode invalid = valid.deepCopy();
            ((ObjectNode) invalid.path("device_model")).set("class", value);
            cases.add(invalid);
        }
        ObjectNode stringStatus = valid.deepCopy();
        stringStatus.put("device_online_status", "false");
        cases.add(stringStatus);
        ObjectNode missingClass = valid.deepCopy();
        ((ObjectNode) missingClass.path("device_model")).remove("class");
        cases.add(missingClass);
        return cases.stream();
    }

    @ParameterizedTest
    @ValueSource(ints = {201, 204, 301, 302, 401, 403, 429, 500})
    void listDevices_shouldFail_whenHttpNot200(final int status) {
        responses.add(response(status, PRIVATE_MARKER));
        assertFailure(HttpStatus.BAD_GATEWAY);
    }

    @Test
    void listDevices_shouldFail_whenResponseBodyMissing() {
        responses.add(response(200, null));
        assertFailure(HttpStatus.BAD_GATEWAY);
    }

    @Test
    void listDevices_shouldRestoreInterrupt_whenSendInterrupted() throws Exception {
        CompletableFuture<HttpResponse<String>> exchange = new CompletableFuture<>();
        doReturn(exchange).when(httpClient).sendAsync(any(HttpRequest.class), any());
        try {
            Thread.currentThread().interrupt();
            assertFailure(HttpStatus.BAD_GATEWAY);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            assertThat(exchange.isCancelled()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void listDevices_shouldCancelExchange_whenResponseBodyTimesOut() throws Exception {
        CompletableFuture<HttpResponse<String>> exchange = mock(CompletableFuture.class);
        doReturn(exchange).when(httpClient).sendAsync(any(HttpRequest.class), any());
        doThrow(new TimeoutException(PRIVATE_MARKER)).when(exchange).get(anyLong(), eq(TimeUnit.NANOSECONDS));
        assertFailure(HttpStatus.BAD_GATEWAY);
        verify(exchange).get(eq(Duration.ofSeconds(15).toNanos()), eq(TimeUnit.NANOSECONDS));
        verify(exchange).cancel(true);
    }

    @Test
    void listDevices_shouldFail_whenExchangeCancelled() {
        CompletableFuture<HttpResponse<String>> exchange = new CompletableFuture<>();
        exchange.cancel(true);
        doReturn(exchange).when(httpClient).sendAsync(any(HttpRequest.class), any());
        assertFailure(HttpStatus.BAD_GATEWAY);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void listDevices_shouldSanitizeLogsAndException_whenTransportFails(final boolean timeout) throws Exception {
        IOException failure = timeout ? new HttpTimeoutException(PRIVATE_MARKER) : new IOException(PRIVATE_MARKER);
        doReturn(CompletableFuture.failedFuture(failure)).when(httpClient).sendAsync(any(HttpRequest.class), any());
        Logger logger = (Logger) LoggerFactory.getLogger(PlatformAssetInventoryService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertFailure(HttpStatus.BAD_GATEWAY);
            assertThat(appender.list).isNotEmpty().allSatisfy(event -> {
                assertThat(event.getFormattedMessage()).doesNotContain(PRIVATE_MARKER, "gateway.example", "user_id");
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @ParameterizedTest
    @MethodSource("invalidConfigurations")
    void listDevices_shouldReturn503WithoutSending_whenConfigurationInvalid(final DashboardInventoryProperties props) {
        service = new PlatformAssetInventoryService(props, httpClient, MAPPER);
        assertFailure(HttpStatus.SERVICE_UNAVAILABLE);
        verifyNoInteractions(httpClient);
    }

    private static Stream<DashboardInventoryProperties> invalidConfigurations() {
        return Stream.of(new DashboardInventoryProperties(null, null, null, null, null),
                new DashboardInventoryProperties("https://gateway.example/path", "443", "", "", ""),
                new DashboardInventoryProperties("gateway.example/path", "443", "", "", ""),
                new DashboardInventoryProperties("user@gateway.example", "443", "", "", ""),
                new DashboardInventoryProperties("gateway.example?query", "443", "", "", ""),
                new DashboardInventoryProperties("gateway.example#fragment", "443", "", "", ""),
                new DashboardInventoryProperties("gateway.example:8443", "443", "", "", ""),
                new DashboardInventoryProperties("gateway.example", "0", "", "", ""),
                new DashboardInventoryProperties("gateway.example", "65536", "", "", ""),
                new DashboardInventoryProperties("gateway.example", "not-a-port", "", "", ""),
                new DashboardInventoryProperties("gateway.example", "443", "", PRIVATE_MARKER, ""),
                new DashboardInventoryProperties("gateway.example", "443", "user_id", "", ""),
                new DashboardInventoryProperties("gateway.example", "443", "auth_keys", PRIVATE_MARKER, ""),
                new DashboardInventoryProperties("gateway.example", "443", "Content-Type", PRIVATE_MARKER, ""),
                new DashboardInventoryProperties("gateway.example", "443", "invalid key", PRIVATE_MARKER, ""),
                new DashboardInventoryProperties("gateway.example", "443", "user_id", "bad\r\nvalue", ""));
    }

    @Test
    void listDevices_shouldOmitAuth_whenBothAuthFieldsEmpty() {
        service = new PlatformAssetInventoryService(
                new DashboardInventoryProperties("gateway.example", null, null, null, null), httpClient, MAPPER);
        enqueue(page(1, 0));
        enqueue(page(1, 0));
        service.listDevices();
        assertThat(requests.get(0).uri().getPort()).isEqualTo(443);
        assertThat(requests.get(0).headers().map()).hasSize(1).containsKey("Content-Type");
    }

    @Test
    void listDevices_shouldRefetch_whenPreviousCallSucceeded() {
        enqueue(page(1, 1, device("dock", "dock", true)));
        enqueue(page(1, 0));
        assertThat(service.listDevices()).containsExactly(new AssetDevice("dock", "dock", true));
        enqueue(page(1, 1, device("dock", "dock", false)));
        enqueue(page(1, 0));
        assertThat(service.listDevices()).containsExactly(new AssetDevice("dock", "dock", false));
        assertThat(requests).hasSize(4);
    }

    @Test
    void listDevices_shouldFail_whenAssociationsTooDeep() {
        ObjectNode root = device("root", "dock", true);
        ObjectNode current = root;
        for (int index = 0; index < 34; index++) {
            ObjectNode child = device("child-" + index, "drone", true);
            current.set("associate_drone_device_info", child);
            current = child;
        }
        enqueue(page(1, 1, root));
        assertFailure(HttpStatus.BAD_GATEWAY);
    }

    @Test
    void getHttpClient_shouldLazilyUseDefaultTlsAndNoRedirects_whenNoCaConfigured() throws Exception {
        PlatformAssetInventoryService realClient = new PlatformAssetInventoryService(PROPERTIES);
        assertThat(ReflectionTestUtils.getField(realClient, "httpClient")).isNull();
        HttpClient client = ReflectionTestUtils.invokeMethod(realClient, "getHttpClient");
        assertThat(client.sslContext()).isSameAs(SSLContext.getDefault());
        assertThat(client.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
        assertThat(client.connectTimeout()).contains(Duration.ofSeconds(15));
        assertThat(ReflectionTestUtils.<HttpClient>invokeMethod(realClient, "getHttpClient")).isSameAs(client);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void getHttpClient_shouldRetryAndReuse_whenPemOrDerBecomesAvailable(final boolean pem, @TempDir final Path directory)
            throws Exception {
        Path path = directory.resolve(pem ? "ca.pem" : "ca.der");
        service = new PlatformAssetInventoryService(new DashboardInventoryProperties(
                "gateway.example", "443", "", "", path.toString()));
        assertThat(ReflectionTestUtils.getField(service, "httpClient")).isNull();
        assertFailure(HttpStatus.SERVICE_UNAVAILABLE);
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        X509TrustManager manager = Arrays.stream(factory.getTrustManagers()).filter(X509TrustManager.class::isInstance)
                .map(X509TrustManager.class::cast).findFirst().orElseThrow();
        X509Certificate certificate = manager.getAcceptedIssuers()[0];
        if (pem) {
            String encoded = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(certificate.getEncoded());
            Files.writeString(path, "-----BEGIN CERTIFICATE-----\n" + encoded + "\n-----END CERTIFICATE-----\n");
        } else {
            Files.write(path, certificate.getEncoded());
        }
        // 只触发客户端初始化，不向真实网关发送请求。
        HttpClient client = ReflectionTestUtils.invokeMethod(service, "getHttpClient");
        assertThat(client.sslContext().getProtocol()).isEqualTo("TLS");
        assertThat(client.sslContext()).isNotSameAs(SSLContext.getDefault());
        assertThat(client.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
        Files.writeString(path, "invalid after initialization");
        assertThat(ReflectionTestUtils.<HttpClient>invokeMethod(service, "getHttpClient")).isSameAs(client);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "empty", "invalid"})
    void listDevices_shouldSanitize503PerRequest_whenCaInvalid(final String kind, @TempDir final Path directory)
            throws Exception {
        Path path = directory.resolve(PRIVATE_MARKER + ".pem");
        if (!"missing".equals(kind)) {
            Files.writeString(path, "empty".equals(kind) ? "" : PRIVATE_MARKER);
        }
        service = new PlatformAssetInventoryService(new DashboardInventoryProperties(
                "gateway.example", "443", "", "", path.toString()));
        assertThat(ReflectionTestUtils.getField(service, "httpClient")).isNull();
        assertFailure(HttpStatus.SERVICE_UNAVAILABLE);
        assertFailure(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(ReflectionTestUtils.getField(service, "httpClient")).isNull();
    }

    @Test
    void context_shouldStartAndKeepOtherBeansAvailable_whenInventoryCaMissing(@TempDir final Path directory) {
        DashboardInventoryProperties properties = new DashboardInventoryProperties(
                "gateway.example", "443", "user_id", PRIVATE_MARKER,
                directory.resolve(PRIVATE_MARKER + ".pem").toString());
        new ApplicationContextRunner()
                .withBean(PlatformAssetInventoryService.class, () -> new PlatformAssetInventoryService(properties))
                .withBean("unrelatedService", String.class, () -> "available")
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(PlatformAssetInventoryService.class);
                    assertThat(context.getBean("unrelatedService")).isEqualTo("available");
                    service = context.getBean(PlatformAssetInventoryService.class);
                    assertThat(ReflectionTestUtils.getField(service, "httpClient")).isNull();
                    assertFailure(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(context.isActive()).isTrue();
                    assertThat(context.getBean("unrelatedService")).isEqualTo("available");
                });
    }

    @Test
    void getHttpClient_shouldPublishOneClient_whenInitializedConcurrently() throws Exception {
        PlatformAssetInventoryService realClient = new PlatformAssetInventoryService(PROPERTIES);
        int callers = 8;
        ExecutorService executor = Executors.newFixedThreadPool(callers);
        CountDownLatch ready = new CountDownLatch(callers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<HttpClient>> clients = new ArrayList<>();
        try {
            for (int index = 0; index < callers; index++) {
                clients.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("test start timed out");
                    }
                    return ReflectionTestUtils.<HttpClient>invokeMethod(realClient, "getHttpClient");
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            HttpClient client = clients.get(0).get(5, TimeUnit.SECONDS);
            assertThat(client).isNotNull();
            for (Future<HttpClient> initialized : clients) {
                assertThat(initialized.get(5, TimeUnit.SECONDS)).isSameAs(client);
            }
            assertThat(ReflectionTestUtils.getField(realClient, "httpClient")).isSameAs(client);
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void listDevices_shouldUseInjectedClient_whenCaMissing(@TempDir final Path directory) {
        service = new PlatformAssetInventoryService(new DashboardInventoryProperties(
                "gateway.example", "443", "", "", directory.resolve("missing.pem").toString()), httpClient, MAPPER);
        enqueue(page(1, 0));
        enqueue(page(1, 0));
        assertThat(service.listDevices()).isEmpty();
        assertThat(requests).hasSize(2);
        assertThat(ReflectionTestUtils.getField(service, "httpClient")).isSameAs(httpClient);
    }

    private void assertFailure(final HttpStatus status) {
        ResponseStatusException failure = assertThrows(ResponseStatusException.class, service::listDevices);
        assertThat(failure.getStatusCode()).isEqualTo(status);
        assertThat(failure).hasNoCause().hasMessageNotContaining(PRIVATE_MARKER)
                .hasMessageNotContaining("gateway.example").hasMessageNotContaining("user_id");
    }

    private void enqueue(final ObjectNode page) {
        responses.add(response(200, page.toString()));
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<String> response(final int status, final String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        doReturn(status).when(response).statusCode();
        doReturn(body).when(response).body();
        return response;
    }

    private static ObjectNode device(final String sn, final String deviceClass, final boolean online) {
        ObjectNode node = MAPPER.createObjectNode().put("device_sn", sn).put("device_online_status", online);
        node.putObject("device_model").put("class", deviceClass);
        node.putNull("associate_drone_device_info").putNull("associate_relay_device_info")
                .putNull("associate_dock_device_info").putNull("associate_power_device_info");
        return node;
    }

    private static ObjectNode[] devices(final String prefix, final String deviceClass, final int from, final int to) {
        return java.util.stream.IntStream.range(from, to).mapToObj(index -> device(prefix + index, deviceClass, true))
                .toArray(ObjectNode[]::new);
    }

    private static ObjectNode page(final int page, final int total, final JsonNode... devices) {
        ObjectNode root = MAPPER.createObjectNode().put("code", 0);
        ObjectNode data = root.putObject("data");
        data.putObject("pagination").put("page_num", page).put("page_size", 200).put("total", total);
        ArrayNode list = data.putArray("list");
        for (JsonNode device : devices) {
            list.add(device);
        }
        return root;
    }

    private static JsonNode requestBody(final HttpRequest request) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        CompletableFuture<Void> completed = new CompletableFuture<>();
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            @Override
            public void onSubscribe(final Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(final ByteBuffer buffer) {
                byte[] bytes = new byte[buffer.remaining()];
                buffer.get(bytes);
                output.writeBytes(bytes);
            }

            @Override
            public void onError(final Throwable error) {
                completed.completeExceptionally(error);
            }

            @Override
            public void onComplete() {
                completed.complete(null);
            }
        });
        completed.get(1, TimeUnit.SECONDS);
        return MAPPER.readTree(output.toString(StandardCharsets.UTF_8));
    }
}
