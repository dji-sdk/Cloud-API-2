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

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 访问 FH2 网关（pf-terra）换取模型瓦片临时读取链接所需的配置.
 *
 * <p>瓦片代理直接读私有 MinIO 会被拒绝（403）。平台网关的
 * {@code /pf-terra/model/api/v1/tiles/{对象路径}} 会按对象路径返回 302 到带签名的 MinIO 地址，
 * 鉴权方式与 SDK 的 HTTP 请求一致（{@code auth_keys} + 自定义头），因此无需在 skeleton 里持有 MinIO 凭证。
 *
 * @param address         网关主机（不带 scheme / 端口），为空表示未配置，瓦片代理回退为不签名直读
 * @param port            网关端口（默认 443）
 * @param authHeaderKey   鉴权头名称，如 {@code user_id}；为空则不附带
 * @param authHeaderValue 鉴权头取值
 * @param trustedCertPath 网关自签名 CA 证书文件路径（PEM / DER），为空时使用 JVM 默认信任库
 * @author DJI DevKit Team
 */
@ConfigurationProperties("fh.skeleton.feature.terra.gateway")
public record TerraGatewayProperties(
        String address,
        String port,
        String authHeaderKey,
        String authHeaderValue,
        String trustedCertPath
) {

    /** 默认网关端口. */
    private static final String DEFAULT_PORT = "443";

    /**
     * record 规范构造器：null 值归一为空串 / 默认端口.
     */
    public TerraGatewayProperties {
        address = address == null ? "" : address.trim();
        port = port == null || port.isBlank() ? DEFAULT_PORT : port.trim();
        authHeaderKey = authHeaderKey == null ? "" : authHeaderKey.trim();
        authHeaderValue = authHeaderValue == null ? "" : authHeaderValue;
        trustedCertPath = trustedCertPath == null ? "" : trustedCertPath.trim();
    }

    /**
     * 是否已配置网关地址.
     *
     * @return 配置了网关主机返回 true
     */
    public boolean isConfigured() {
        return !address.isEmpty();
    }
}
