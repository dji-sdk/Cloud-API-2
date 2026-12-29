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

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 平台设备库网关配置。
 *
 * <p>设备库与遥测拓扑是不同的数据源；网关地址与鉴权配置可复用 SDK 网关环境变量。
 *
 * @param address 网关主机，不带 scheme、路径或端口
 * @param port HTTPS 端口，默认 443
 * @param authHeaderKey SDK 鉴权头名称，空值表示不附带鉴权头
 * @param authHeaderValue 鉴权头原始值，不自动添加 Bearer 前缀
 * @param trustedCertPath 额外信任的 PEM / DER CA 文件，空值使用 JVM 默认信任库
 * @author DJI DevKit Team
 */
@ConfigurationProperties("fh.skeleton.feature.dashboard.inventory")
public record DashboardInventoryProperties(String address, String port, String authHeaderKey,
                                          String authHeaderValue, String trustedCertPath) {

    private static final String DEFAULT_PORT = "443";

    /**
     * 归一化配置；鉴权值保持原样，避免改变签名或凭据。
     *
     * @param address 网关主机
     * @param port HTTPS 端口
     * @param authHeaderKey 鉴权头名称
     * @param authHeaderValue 鉴权头原始值
     * @param trustedCertPath CA 文件路径
     */
    public DashboardInventoryProperties {
        address = address == null ? "" : address.trim();
        port = port == null || port.isBlank() ? DEFAULT_PORT : port.trim();
        authHeaderKey = authHeaderKey == null ? "" : authHeaderKey.trim();
        authHeaderValue = authHeaderValue == null ? "" : authHeaderValue;
        trustedCertPath = trustedCertPath == null ? "" : trustedCertPath.trim();
    }

    /**
     * 禁止 record 默认实现把鉴权值或网关配置写入日志。
     *
     * @return 不含配置值的描述
     */
    @Override
    public String toString() {
        return "DashboardInventoryProperties[redacted]";
    }
}
