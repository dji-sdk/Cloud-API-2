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

package com.dji.fh.feature.media.spi.sdk;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link SdkMediaService#normalizeFlightId(String)} 单元测试。
 *
 * @author DJI DevKit Team
 */
@DisplayName("SdkMediaService flightId 规范化")
class SdkMediaServiceFlightIdTest {

    @Test
    @DisplayName("null 规范化为空串（不过滤）")
    void normalizeFlightId_shouldReturnEmpty_whenNull() {
        assertEquals("", SdkMediaService.normalizeFlightId(null));
    }

    @Test
    @DisplayName("纯空白规范化为空串（不过滤）")
    void normalizeFlightId_shouldReturnEmpty_whenBlank() {
        assertEquals("", SdkMediaService.normalizeFlightId("   "));
    }

    @Test
    @DisplayName("首尾空白被去除，中间内容保持不变")
    void normalizeFlightId_shouldTrim_whenSurroundedBySpaces() {
        assertEquals("flight-001", SdkMediaService.normalizeFlightId("  flight-001 "));
    }
}
