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

package com.dji.fh.feature.terra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * TileGatewayClient 单元测试 — 覆盖网关换取读取链接的请求构造与响应处理.
 *
 * @author DJI DevKit Team
 */
class TileGatewayClientTest {

    private static final String OBJECT_KEY = "project/abc/terra_b3dms/tileset.json";
    private static final String SIGNED_URL = "http://10.0.0.2:30802/bucket/project/abc/tileset.json?X-Amz-Signature=x";

    private HttpClient httpClient;
    private TileGatewayClient client;

    @BeforeEach
    void setUp() {
        httpClient = mock(HttpClient.class);
        TerraGatewayProperties properties =
                new TerraGatewayProperties("10.0.0.1", "30812", "user_id", "u-001", "");
        client = new TileGatewayClient(properties, httpClient);
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<Void> response(final int status, final Map<String, List<String>> headers) {
        HttpResponse<Void> response = mock(HttpResponse.class);
        doReturn(status).when(response).statusCode();
        doReturn(HttpHeaders.of(headers, (k, v) -> true)).when(response).headers();
        return response;
    }

    @Test
    void resolveReadUrl_shouldReturnLocation_whenGatewayRedirects() throws Exception {
        HttpResponse<Void> redirect = response(302, Map.of("Location", List.of(SIGNED_URL)));
        doReturn(redirect).when(httpClient).send(any(HttpRequest.class), any());

        assertThat(client.resolveReadUrl(OBJECT_KEY)).isEqualTo(SIGNED_URL);
    }

    @Test
    void resolveReadUrl_shouldSendSdkAuthHeaders_whenAuthHeaderConfigured() throws Exception {
        HttpResponse<Void> redirect = response(302, Map.of("Location", List.of(SIGNED_URL)));
        doReturn(redirect).when(httpClient).send(any(HttpRequest.class), any());

        client.resolveReadUrl(OBJECT_KEY);

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any());
        HttpRequest sent = captor.getValue();
        assertThat(sent.uri().toString())
                .isEqualTo("https://10.0.0.1:30812/gateway/pf-terra/model/api/v1/tiles/" + OBJECT_KEY);
        assertThat(sent.headers().firstValue("auth_keys")).contains("user_id");
        assertThat(sent.headers().firstValue("user_id")).contains("u-001");
    }

    @Test
    void resolveReadUrl_shouldNotSendAuthHeaders_whenAuthHeaderKeyBlank() throws Exception {
        client = new TileGatewayClient(
                new TerraGatewayProperties("10.0.0.1", "30812", "", "", ""), httpClient);
        HttpResponse<Void> redirect = response(302, Map.of("Location", List.of(SIGNED_URL)));
        doReturn(redirect).when(httpClient).send(any(HttpRequest.class), any());

        client.resolveReadUrl(OBJECT_KEY);

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any());
        assertThat(captor.getValue().headers().firstValue("auth_keys")).isEmpty();
    }

    @Test
    void resolveReadUrl_shouldThrowIOException_whenGatewayReturnsNonRedirect() throws Exception {
        HttpResponse<Void> unauthorized = response(401, Map.of());
        doReturn(unauthorized).when(httpClient).send(any(HttpRequest.class), any());

        assertThatThrownBy(() -> client.resolveReadUrl(OBJECT_KEY))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("401");
    }

    @Test
    void resolveReadUrl_shouldThrowIOException_whenLocationMissing() throws Exception {
        HttpResponse<Void> noLocation = response(302, Map.of());
        doReturn(noLocation).when(httpClient).send(any(HttpRequest.class), any());

        assertThatThrownBy(() -> client.resolveReadUrl(OBJECT_KEY))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Location");
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<String> bodyResponse(final int status, final String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        doReturn(status).when(response).statusCode();
        doReturn(body).when(response).body();
        return response;
    }

    @Test
    void fetchImageryCoverage_shouldCallTilesListAndComputeCoverage() throws Exception {
        String body = "{\"code\":0,\"data\":{\"tiles_list\":{"
                + "\"12\":{\"3344\":[{\"begin_y\":1784,\"end_y\":1784}]},"
                + "\"20\":{\"856259\":[{\"begin_y\":456738,\"end_y\":456739}]}}}}";
        doReturn(bodyResponse(200, body)).when(httpClient).send(any(HttpRequest.class), any());

        var coverage = client.fetchImageryCoverage(1716L).orElseThrow();

        assertThat(coverage.minZoom()).isEqualTo(12);
        assertThat(coverage.maxZoom()).isEqualTo(20);
        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any());
        assertThat(captor.getValue().uri().getPath())
                .isEqualTo("/gateway/pf-terra/api/v1/models/files/1716/tiles-list");
        assertThat(captor.getValue().headers().firstValue("user_id")).contains("u-001");
    }

    @Test
    void fetchImageryCoverage_shouldThrowIOException_whenGatewayReturnsError() throws Exception {
        doReturn(bodyResponse(500, "")).when(httpClient).send(any(HttpRequest.class), any());

        assertThatThrownBy(() -> client.fetchImageryCoverage(1716L))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("500");
    }

    @Test
    void isAvailable_shouldBeFalse_whenAddressBlank() {
        TileGatewayClient unconfigured = new TileGatewayClient(
                new TerraGatewayProperties(null, null, null, null, null), httpClient);

        assertThat(unconfigured.isAvailable()).isFalse();
        assertThat(client.isAvailable()).isTrue();
    }

    @Test
    void properties_shouldDefaultPortTo443_whenPortBlank() {
        TerraGatewayProperties properties = new TerraGatewayProperties("10.0.0.1", " ", null, null, null);

        assertThat(properties.port()).isEqualTo("443");
        assertThat(properties.authHeaderValue()).isEmpty();
    }

    @Test
    void createSslContext_shouldReturnNull_whenPathBlank() {
        assertThat(GatewaySslContextFactory.create("")).isNull();
        assertThat(GatewaySslContextFactory.create(null)).isNull();
    }

    @Test
    void createSslContext_shouldThrow_whenFileMissing() {
        assertThatThrownBy(() -> GatewaySslContextFactory.create("/nonexistent/ca.pem"))
                .isInstanceOf(IllegalStateException.class);
    }
}
