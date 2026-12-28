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

package com.dji.fh.feature.dashboard.spi;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link FlightTaskSuspendRules} 单元测试。
 *
 * <p>规则对齐平台 es-task-management：挂起白名单 {@code SuspendableStatuses = {Waiting, Preparing}}，
 * 解除挂起白名单 {@code {Suspended}}。执行中的任务调用挂起接口必然返回 219015（HYAPP-201219）。
 *
 * @author DJI DevKit Team
 */
class FlightTaskSuspendRulesTest {

    @ParameterizedTest
    @ValueSource(strings = {"CREATED", "PREPARING"})
    void canSuspend_shouldReturnTrue_whenTaskHasNotStarted(String status) {
        assertThat(FlightTaskSuspendRules.canSuspend(status)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"QUEUED", "EXECUTING", "PAUSED", "SUSPENDED",
            "SUCCESS", "FAILED", "CANCELLED", "UNKNOWN"})
    void canSuspend_shouldReturnFalse_whenPlatformRejectsSuspend(String status) {
        assertThat(FlightTaskSuspendRules.canSuspend(status)).isFalse();
    }

    @Test
    void canSuspend_shouldReturnFalse_whenStatusIsNull() {
        assertThat(FlightTaskSuspendRules.canSuspend(null)).isFalse();
    }

    @Test
    void canResume_shouldReturnTrue_whenTaskIsSuspended() {
        assertThat(FlightTaskSuspendRules.canResume("SUSPENDED")).isTrue();
    }

    /** 飞行中暂停（PAUSED，平台状态 3）不在解除挂起白名单内，恢复会被平台拒绝。 */
    @ParameterizedTest
    @ValueSource(strings = {"PAUSED", "CREATED", "PREPARING", "QUEUED", "EXECUTING",
            "SUCCESS", "FAILED", "CANCELLED"})
    void canResume_shouldReturnFalse_whenTaskIsNotSuspended(String status) {
        assertThat(FlightTaskSuspendRules.canResume(status)).isFalse();
    }

    @Test
    void canResume_shouldReturnFalse_whenStatusIsNull() {
        assertThat(FlightTaskSuspendRules.canResume(null)).isFalse();
    }
}
