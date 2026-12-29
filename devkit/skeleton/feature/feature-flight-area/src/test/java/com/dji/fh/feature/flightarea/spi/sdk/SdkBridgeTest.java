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

package com.dji.fh.feature.flightarea.spi.sdk;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SdkBridge 时间戳归一化单元测试。
 *
 * @author DJI DevKit Team
 */
class SdkBridgeTest {

    @Test
    void normalizeToEpochSeconds_shouldDivideBy1000_whenMilliseconds() {
        assertThat(SdkBridge.normalizeToEpochSeconds(1_700_000_000_000L)).isEqualTo(1_700_000_000L);
    }

    @Test
    void normalizeToEpochSeconds_shouldKeepValue_whenSeconds() {
        assertThat(SdkBridge.normalizeToEpochSeconds(1_700_000_000L)).isEqualTo(1_700_000_000L);
        assertThat(SdkBridge.normalizeToEpochSeconds(0L)).isZero();
    }
}
