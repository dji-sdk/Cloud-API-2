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

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 向埋点上报服务上报 MCP Server 工具使用量（U3 埋点 AI03/AI04/AI18）。
 *
 * <p>上报为「累计增量」语义：本类在内存中累加计数，按 {@code flush-interval-ms}
 * 定期批量 POST，每次携带自上次 flush 以来的增量 {@code payload.value}，由服务端累加。
 * 失败时把增量加回计数，下次重试，不阻塞工具执行。
 *
 * <p>映射（见埋点上报服务 {@code reportAITool}）：
 * <ul>
 *   <li>{@code mcp} → AI03 MCP 调用量</li>
 *   <li>{@code mcp_success} → AI04 MCP 成功数</li>
 * </ul>
 *
 * <p>AI18 模拟器调用量不在本类采集：模拟器不一定经 MCP 创建，已改为由
 * 设备模拟器服务在设备创建时直接上报（唯一来源）。
 *
 * <p>关闭或未配置 base-url 时整体 no-op（不创建线程、不计数）。
 *
 * @author DJI FlightHub SDK Team
 */
@Component
public class BeaconReporter {

    private static final Logger log = LoggerFactory.getLogger(BeaconReporter.class);

    /** AI03 MCP 调用量事件名。 */
    public static final String EVENT_MCP_CALL = "mcp";

    /** AI04 MCP 成功数事件名。 */
    public static final String EVENT_MCP_SUCCESS = "mcp_success";

    private static final String SOURCE = "mcp-server";

    private final BeaconReporterProperties properties;

    private final ObjectMapper objectMapper;

    private final RestClient restClient;

    private final ScheduledExecutorService scheduler;

    private final AtomicLong mcpCalls = new AtomicLong();

    private final AtomicLong mcpSuccess = new AtomicLong();

    /**
     * 构造上报器；仅当配置启用时创建 HTTP 客户端与定时 flush 线程。
     *
     * @param properties   上报配置
     * @param objectMapper JSON 序列化器
     */
    public BeaconReporter(BeaconReporterProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        if (!properties.isActive()) {
            this.restClient = null;
            this.scheduler = null;
            log.debug("Beacon reporter disabled (enabled={}, baseUrl={})",
                    properties.isEnabled(), properties.getBaseUrl());
            return;
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) properties.getConnectTimeoutMs());
        factory.setReadTimeout((int) properties.getReadTimeoutMs());
        this.restClient = RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(factory)
                .build();
        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "beacon-reporter-flush");
            thread.setDaemon(true);
            return thread;
        });
        long interval = properties.getFlushIntervalMs();
        scheduler.scheduleWithFixedDelay(this::flushSafely, interval, interval, TimeUnit.MILLISECONDS);
        log.info("Beacon reporter enabled: baseUrl={}, reportPath={}, flushIntervalMs={}",
                properties.getBaseUrl(), properties.getReportPath(), interval);
    }

    /**
     * 记录一次 MCP 工具调用（工具 handler 实际执行时调用）。
     *
     * @param success 执行是否成功
     */
    public void recordMcpCall(boolean success) {
        if (restClient == null) {
            return;
        }
        mcpCalls.incrementAndGet();
        if (success) {
            mcpSuccess.incrementAndGet();
        }
    }

    private void flushSafely() {
        try {
            flush();
        } catch (Exception e) {
            log.warn("Beacon reporter flush failed: {}", e.getMessage());
        }
    }

    /**
     * 立即上报当前累计增量（测试与关闭时调用）。
     */
    void flush() {
        if (restClient == null) {
            return;
        }
        flushCounter(mcpCalls, EVENT_MCP_CALL);
        flushCounter(mcpSuccess, EVENT_MCP_SUCCESS);
    }

    private void flushCounter(AtomicLong counter, String event) {
        // getAndSet(0) 与 incrementAndGet 构成原子读清，避免 sumThenReset 在并发累加时丢计数
        long value = counter.getAndSet(0);
        if (value <= 0) {
            return;
        }
        if (!postDelta(event, value)) {
            counter.addAndGet(value);
        }
    }

    /**
     * 上报单个事件增量。失败时返回 false，由调用方把增量加回计数。
     *
     * @param event 事件名
     * @param value 增量
     * @return true 表示上报成功
     */
    protected boolean postDelta(String event, long value) {
        if (restClient == null) {
            return false;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "ai_tool");
        body.put("event", event);
        if (!properties.getLicenseId().isBlank()) {
            body.put("license_id", properties.getLicenseId());
        }
        body.put("timestamp", Instant.now().getEpochSecond());
        body.put("payload", Map.of("value", value, "source", SOURCE));
        try {
            String json = objectMapper.writeValueAsString(body);
            restClient.post()
                    .uri(properties.getReportPath())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json)
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (Exception e) {
            log.warn("Beacon report failed: event={}, value={}, error={}", event, value, e.getMessage());
            return false;
        }
    }

    /**
     * 关闭时做最后一次 flush 并停止定时线程。
     */
    @PreDestroy
    public void close() {
        if (scheduler != null) {
            flushSafely();
            scheduler.shutdownNow();
        }
    }
}
