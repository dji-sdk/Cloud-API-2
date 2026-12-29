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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link BeaconReporterProperties} 默认值与边界回落测试。
 */
class BeaconReporterPropertiesTest {

    @Test
    void defaultsAreDisabled() {
        BeaconReporterProperties properties = new BeaconReporterProperties();
        assertFalse(properties.isEnabled());
        assertFalse(properties.isActive());
        assertEquals("", properties.getBaseUrl());
        assertEquals("", properties.getLicenseId());
        assertEquals(BeaconReporterProperties.DEFAULT_REPORT_PATH, properties.getReportPath());
        assertTrue(properties.getConnectTimeoutMs() > 0);
        assertTrue(properties.getReadTimeoutMs() > 0);
        assertTrue(properties.getFlushIntervalMs() > 0);
    }

    @Test
    void activeRequiresEnabledAndBaseUrl() {
        BeaconReporterProperties properties = new BeaconReporterProperties();
        properties.setEnabled(true);
        assertFalse(properties.isActive());

        properties.setBaseUrl("http://reporter:8080");
        assertTrue(properties.isActive());

        properties.setBaseUrl("   ");
        assertFalse(properties.isActive());
    }

    @Test
    void nullAndBlankValuesFallBack() {
        BeaconReporterProperties properties = new BeaconReporterProperties();
        properties.setBaseUrl(null);
        properties.setLicenseId(null);
        properties.setReportPath("  ");
        properties.setFlushIntervalMs(0);

        assertEquals("", properties.getBaseUrl());
        assertEquals("", properties.getLicenseId());
        assertEquals(BeaconReporterProperties.DEFAULT_REPORT_PATH, properties.getReportPath());
        assertTrue(properties.getFlushIntervalMs() > 0);
    }
}
