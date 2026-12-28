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

package com.dji.flighthub.mcp.beacon;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 承载向埋点上报服务上报 AI 工具使用量（AI03/AI04/AI18）所需的配置项。
 *
 * <p>默认关闭：未配置 {@code beacon.reporter.enabled=true} 或未配置 base-url 时整体 no-op，
 * 不影响 MCP Server 正常运行。上层通过环境变量 {@code FH_BEACON_REPORTER_*} 覆盖。
 *
 * @author DJI FlightHub SDK Team
 */
@Component
@ConfigurationProperties(prefix = "beacon.reporter")
public class BeaconReporterProperties {

    /** 默认上报路径（埋点上报服务统一上报接口）。 */
    public static final String DEFAULT_REPORT_PATH = "/pf-beacon/ingest/inner/v1/report";

    private static final long DEFAULT_CONNECT_TIMEOUT_MS = 2000L;

    private static final long DEFAULT_READ_TIMEOUT_MS = 3000L;

    private static final long DEFAULT_FLUSH_INTERVAL_MS = 60000L;

    /** 总开关，默认关闭。 */
    private boolean enabled = false;

    /** 埋点上报服务基础地址，例如 http://beacon-reporter.example.com:8080；为空时 no-op。 */
    private String baseUrl = "";

    /** 上报路径，默认 {@link #DEFAULT_REPORT_PATH}。 */
    private String reportPath = DEFAULT_REPORT_PATH;

    /** 数据归属 license；留空则由服务端回落部署 license。 */
    private String licenseId = "";

    /** HTTP 连接超时（毫秒）。 */
    private long connectTimeoutMs = DEFAULT_CONNECT_TIMEOUT_MS;

    /** HTTP 读取超时（毫秒）。 */
    private long readTimeoutMs = DEFAULT_READ_TIMEOUT_MS;

    /** 批量上报间隔（毫秒）；累计计数定期 flush。 */
    private long flushIntervalMs = DEFAULT_FLUSH_INTERVAL_MS;

    /**
     * 判断上报是否处于可用状态（开关打开且 base-url 非空）。
     *
     * @return true 表示启用
     */
    public boolean isActive() {
        return enabled && baseUrl != null && !baseUrl.isBlank();
    }

    /**
     * 获取开关状态。
     *
     * @return true 表示启用
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 设置开关状态。
     *
     * @param enabled 是否启用
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * 获取埋点上报服务基础地址。
     *
     * @return 基础地址
     */
    public String getBaseUrl() {
        return baseUrl;
    }

    /**
     * 设置埋点上报服务基础地址。
     *
     * @param baseUrl 基础地址
     */
    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl == null ? "" : baseUrl;
    }

    /**
     * 获取上报路径。
     *
     * @return 上报路径
     */
    public String getReportPath() {
        return reportPath;
    }

    /**
     * 设置上报路径；空值时回落默认路径。
     *
     * @param reportPath 上报路径
     */
    public void setReportPath(String reportPath) {
        this.reportPath = reportPath == null || reportPath.isBlank() ? DEFAULT_REPORT_PATH : reportPath;
    }

    /**
     * 获取数据归属 license。
     *
     * @return license 标识，可能为空
     */
    public String getLicenseId() {
        return licenseId;
    }

    /**
     * 设置数据归属 license。
     *
     * @param licenseId license 标识
     */
    public void setLicenseId(String licenseId) {
        this.licenseId = licenseId == null ? "" : licenseId;
    }

    /**
     * 获取连接超时（毫秒）。
     *
     * @return 连接超时
     */
    public long getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    /**
     * 设置连接超时（毫秒）。
     *
     * @param connectTimeoutMs 连接超时
     */
    public void setConnectTimeoutMs(long connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    /**
     * 获取读取超时（毫秒）。
     *
     * @return 读取超时
     */
    public long getReadTimeoutMs() {
        return readTimeoutMs;
    }

    /**
     * 设置读取超时（毫秒）。
     *
     * @param readTimeoutMs 读取超时
     */
    public void setReadTimeoutMs(long readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }

    /**
     * 获取批量上报间隔（毫秒）。
     *
     * @return flush 间隔
     */
    public long getFlushIntervalMs() {
        return flushIntervalMs;
    }

    /**
     * 设置批量上报间隔（毫秒）；非正值回落默认。
     *
     * @param flushIntervalMs flush 间隔
     */
    public void setFlushIntervalMs(long flushIntervalMs) {
        this.flushIntervalMs = flushIntervalMs > 0 ? flushIntervalMs : DEFAULT_FLUSH_INTERVAL_MS;
    }
}
