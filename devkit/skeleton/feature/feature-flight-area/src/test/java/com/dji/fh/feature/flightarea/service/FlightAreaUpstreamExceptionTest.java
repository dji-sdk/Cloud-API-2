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

package com.dji.fh.feature.flightarea.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * FlightAreaUpstreamException 工厂方法测试：区分「调用失败」与「底座不可用」，并保留原因与 cause。
 *
 * @author DJI DevKit Team
 */
class FlightAreaUpstreamExceptionTest {

    @Test
    void failed_shouldNotBeUnavailable_andKeepMessageAndCause() {
        RuntimeException cause = new RuntimeException("timeout");

        FlightAreaUpstreamException e = FlightAreaUpstreamException.failed("查询飞行区域失败", cause);

        assertThat(e.isUnavailable()).isFalse();
        assertThat(e.getMessage()).isEqualTo("查询飞行区域失败");
        assertThat(e.getCause()).isSameAs(cause);
    }

    @Test
    void unavailable_shouldBeUnavailable_andKeepMessageAndCause() {
        IllegalStateException cause = new IllegalStateException("sdk not initialized");

        FlightAreaUpstreamException e = FlightAreaUpstreamException.unavailable("底座 SDK 未就绪", cause);

        assertThat(e.isUnavailable()).isTrue();
        assertThat(e.getMessage()).isEqualTo("底座 SDK 未就绪");
        assertThat(e.getCause()).isSameAs(cause);
    }
}
