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

import com.dji.fh.feature.terra.dto.ImageryCoverageDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import javax.net.ssl.SSLContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 向 FH2 网关换取模型瓦片的临时读取链接.
 *
 * <p>调用 {@code GET /gateway/pf-terra/model/api/v1/tiles/{对象路径}}，网关校验 SDK 同款鉴权头后
 * 返回 302，{@code Location} 即带签名的 MinIO 地址。本类不跟随重定向，只取 {@code Location}，
 * 由瓦片代理再去读取内容。
 *
 * @author DJI DevKit Team
 */
public class TileGatewayClient {

    private static final Logger LOG = LoggerFactory.getLogger(TileGatewayClient.class);

    /** 网关换取读取链接接口的路径前缀. */
    private static final String TILE_READ_PATH = "/gateway/pf-terra/model/api/v1/tiles/";

    /** SDK HTTP 鉴权头声明头：值为实际鉴权头的名称. */
    private static final String AUTH_KEYS_HEADER = "auth_keys";

    /** 网关查询模型瓦片清单接口的路径前缀（后接 {fileId}/tiles-list）. */
    private static final String FILES_PATH = "/gateway/pf-terra/api/v1/models/files/";

    /** 瓦片清单接口路径后缀. */
    private static final String TILES_LIST_SUFFIX = "/tiles-list";

    /** HTTP 200. */
    private static final int HTTP_OK = 200;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 请求超时. */
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    /** 重定向状态码下限（含）. */
    private static final int REDIRECT_MIN = 300;

    /** 重定向状态码上限（不含）. */
    private static final int REDIRECT_MAX = 400;

    private final TerraGatewayProperties properties;
    private final HttpClient httpClient;

    /**
     * 构造客户端，按配置创建 HttpClient（不跟随重定向）.
     *
     * @param properties 网关配置
     */
    public TileGatewayClient(final TerraGatewayProperties properties) {
        this(properties, buildHttpClient(properties));
    }

    /**
     * 测试用构造函数 — 允许注入自定义 HttpClient.
     *
     * @param properties 网关配置
     * @param httpClient 自定义 HTTP 客户端
     */
    TileGatewayClient(final TerraGatewayProperties properties, final HttpClient httpClient) {
        this.properties = properties;
        this.httpClient = httpClient;
    }

    private static HttpClient buildHttpClient(final TerraGatewayProperties properties) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(REQUEST_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER);
        SSLContext sslContext = GatewaySslContextFactory.create(properties.trustedCertPath());
        if (sslContext != null) {
            builder.sslContext(sslContext);
        }
        return builder.build();
    }

    /**
     * 是否可用（已配置网关地址）.
     *
     * @return 配置了网关返回 true
     */
    public boolean isAvailable() {
        return properties.isConfigured();
    }

    /**
     * 换取指定对象路径的带签名读取链接.
     *
     * @param objectKey 存储桶内的对象路径，如 {@code project/xxx/tileset.json}
     * @return 带签名的读取地址
     * @throws IOException          网关不可达、返回非重定向状态或缺少 Location
     * @throws InterruptedException 请求被中断
     */
    public String resolveReadUrl(final String objectKey) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder()
                .uri(buildUri(TILE_READ_PATH + objectKey))
                .timeout(REQUEST_TIMEOUT)
                .GET();
        applyAuthHeaders(request);

        HttpResponse<Void> response = httpClient.send(request.build(), HttpResponse.BodyHandlers.discarding());
        int status = response.statusCode();
        if (status < REDIRECT_MIN || status >= REDIRECT_MAX) {
            LOG.warn("网关换取瓦片读取链接失败：status={}, objectKey={}", status, objectKey);
            throw new IOException("网关换取瓦片读取链接失败，HTTP " + status);
        }
        String location = response.headers().firstValue("Location").orElse("");
        if (location.isBlank()) {
            throw new IOException("网关返回重定向但缺少 Location");
        }
        return location;
    }

    /**
     * 查询二维影像的瓦片覆盖范围（由网关 tiles-list 计算）.
     *
     * @param fileId 模型文件 ID
     * @return 覆盖范围；平台没有瓦片清单时返回 empty
     * @throws IOException          网关不可达或返回非 200
     * @throws InterruptedException 请求被中断
     */
    public Optional<ImageryCoverageDto> fetchImageryCoverage(final long fileId)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder()
                .uri(buildUri(FILES_PATH + fileId + TILES_LIST_SUFFIX))
                .timeout(REQUEST_TIMEOUT)
                .GET();
        applyAuthHeaders(request);

        HttpResponse<String> response = httpClient.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != HTTP_OK) {
            LOG.warn("网关查询瓦片清单失败：status={}, fileId={}", response.statusCode(), fileId);
            throw new IOException("网关查询瓦片清单失败，HTTP " + response.statusCode());
        }
        JsonNode root = JSON.readTree(response.body());
        return ImageryCoverageCalculator.fromTilesList(root);
    }

    private void applyAuthHeaders(final HttpRequest.Builder request) {
        if (!properties.authHeaderKey().isEmpty()) {
            request.header(AUTH_KEYS_HEADER, properties.authHeaderKey());
            request.header(properties.authHeaderKey(), properties.authHeaderValue());
        }
    }

    private URI buildUri(final String path) throws IOException {
        try {
            // 多参数构造器会对路径中的非法字符做百分号编码
            return new URI("https", null, properties.address(), Integer.parseInt(properties.port()),
                    path, null, null);
        } catch (URISyntaxException | NumberFormatException e) {
            throw new IOException("无法构造网关地址: " + e.getMessage(), e);
        }
    }
}
