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
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link BeaconReporter} 计数与批量 flush 语义测试（不发起真实 HTTP）。
 */
class BeaconReporterTest {

    private static BeaconReporterProperties activeProperties() {
        BeaconReporterProperties properties = new BeaconReporterProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://localhost:1");
        // 拉长定时 flush，避免测试期间自动触发，由用例显式调用 flush()
        properties.setFlushIntervalMs(3_600_000L);
        return properties;
    }

    @Test
    void flushSendsAccumulatedDeltas() {
        CapturingReporter reporter = new CapturingReporter(activeProperties());
        try {
            reporter.recordMcpCall(true);
            reporter.recordMcpCall(false);
            reporter.recordMcpCall(true);

            reporter.flush();

            assertEquals(3L, reporter.posted(BeaconReporter.EVENT_MCP_CALL));
            assertEquals(2L, reporter.posted(BeaconReporter.EVENT_MCP_SUCCESS));

            // 已 flush 的增量不重复上报
            reporter.clear();
            reporter.flush();
            assertEquals(0L, reporter.totalPosted());
        } finally {
            reporter.close();
        }
    }

    @Test
    void failedPostRetainsCounterForRetry() {
        FlakyReporter reporter = new FlakyReporter(activeProperties());
        try {
            reporter.recordMcpCall(true);

            reporter.failNext = true;
            reporter.flush();
            assertEquals(0L, reporter.posted(BeaconReporter.EVENT_MCP_CALL));

            reporter.failNext = false;
            reporter.flush();
            assertEquals(1L, reporter.posted(BeaconReporter.EVENT_MCP_CALL));
        } finally {
            reporter.close();
        }
    }

    @Test
    void disabledReporterIsNoop() {
        BeaconReporterProperties properties = new BeaconReporterProperties();
        CapturingReporter reporter = new CapturingReporter(properties);
        try {
            reporter.recordMcpCall(true);
            reporter.flush();
            assertEquals(0L, reporter.totalPosted());
        } finally {
            reporter.close();
        }
    }

    @Test
    void postsJsonToConfiguredEndpoint() throws Exception {
        List<String> bodies = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(BeaconReporterProperties.DEFAULT_REPORT_PATH, exchange -> {
            byte[] raw = exchange.getRequestBody().readAllBytes();
            bodies.add(new String(raw, StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        BeaconReporterProperties properties = new BeaconReporterProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setLicenseId("lic_x");
        properties.setFlushIntervalMs(3_600_000L);
        BeaconReporter reporter = new BeaconReporter(properties, new ObjectMapper());
        try {
            reporter.recordMcpCall(true);
            reporter.flush();

            assertEquals(2, bodies.size(), "expected AI03 + AI04 posts");
            assertFalse(bodies.get(0).isBlank());
            boolean hasMcp = bodies.stream().anyMatch(body -> body.contains("\"event\":\"mcp\""));
            boolean hasMcpSuccess = bodies.stream().anyMatch(body -> body.contains("\"event\":\"mcp_success\""));
            assertTrue(hasMcp);
            assertTrue(hasMcpSuccess);
            bodies.forEach(body -> {
                assertTrue(body.contains("\"type\":\"ai_tool\""));
                assertTrue(body.contains("\"license_id\":\"lic_x\""));
                assertTrue(body.contains("\"source\":\"mcp-server\""));
            });
        } finally {
            reporter.close();
            server.stop(0);
        }
    }

    /** 捕获上报增量，不发起 HTTP。 */
    private static class CapturingReporter extends BeaconReporter {

        private final Map<String, Long> posted = new LinkedHashMap<>();

        CapturingReporter(BeaconReporterProperties properties) {
            super(properties, new ObjectMapper());
        }

        @Override
        protected boolean postDelta(String event, long value) {
            posted.merge(event, value, Long::sum);
            return true;
        }

        long posted(String event) {
            return posted.getOrDefault(event, 0L);
        }

        long totalPosted() {
            return posted.values().stream().mapToLong(Long::longValue).sum();
        }

        void clear() {
            posted.clear();
        }
    }

    /** 可模拟单次失败的捕获器，用于验证失败重试。 */
    private static final class FlakyReporter extends CapturingReporter {

        private boolean failNext;

        FlakyReporter(BeaconReporterProperties properties) {
            super(properties);
        }

        @Override
        protected boolean postDelta(String event, long value) {
            if (failNext) {
                return false;
            }
            return super.postDelta(event, value);
        }
    }
}
