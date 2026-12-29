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

import com.dji.fh.feature.dashboard.spi.FlightTaskConflictService.TaskWindow;
import com.dji.fh.feature.dashboard.spi.FlightTaskQueryService.FlightTaskWindow;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link FlightTaskConflicts} 单元测试。
 *
 * <p>覆盖重叠谓词的边界语义（半开区间）、任务参与比对的前置条件，
 * 以及结束时间未知时的保守最小窗口兜底。
 *
 * @author DJI DevKit Team
 */
class FlightTaskConflictsTest {

    private static final long BEGIN = 1700000000L;
    private static final long END = 1700003600L;

    @Test
    void isComparableCandidate_shouldReturnFalse_whenWindowIsNull() {
        assertThat(FlightTaskConflicts.isComparableCandidate(null)).isFalse();
    }

    @Test
    void isComparableCandidate_shouldReturnFalse_whenTaskTypeIsImmediate() {
        assertThat(FlightTaskConflicts.isComparableCandidate(window(1, BEGIN, END))).isFalse();
    }

    @Test
    void isComparableCandidate_shouldReturnFalse_whenBeginAtMissing() {
        assertThat(FlightTaskConflicts.isComparableCandidate(window(2, 0L, END))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void isComparableCandidate_shouldReturnFalse_whenSnIsBlank(String sn) {
        TaskWindow candidate = new TaskWindow("", "任务", sn, 2, BEGIN, END, 0.0);
        assertThat(FlightTaskConflicts.isComparableCandidate(candidate)).isFalse();
    }

    @Test
    void isComparableCandidate_shouldReturnFalse_whenSnIsNull() {
        TaskWindow candidate = new TaskWindow("", "任务", null, 2, BEGIN, END, 0.0);
        assertThat(FlightTaskConflicts.isComparableCandidate(candidate)).isFalse();
    }

    @Test
    void isComparableCandidate_shouldReturnTrue_whenScheduledTaskWithTimeWindow() {
        assertThat(FlightTaskConflicts.isComparableCandidate(window(2, BEGIN, END))).isTrue();
    }

    /**
     * PaaS 协议下 BFF 能产出的定时类 task_type 只有 2（条件任务 = 单次定时），必须参与候选侧比对。
     */
    @Test
    void isComparableCandidate_shouldReturnTrue_whenCandidateIsPaasTimedTask() {
        assertThat(FlightTaskConflicts.isComparableCandidate(window(2, BEGIN, END))).isTrue();
    }

    /**
     * PaaS 创建协议只接受 1/2，其余取值会被 BFF 直接拦截，不会成为候选。
     */
    @ParameterizedTest
    @ValueSource(ints = {3, 4, 5, 6, 7})
    void isComparableCandidate_shouldReturnFalse_whenCandidateTypeIsNotProducibleByBff(int taskType) {
        assertThat(FlightTaskConflicts.isComparableCandidate(window(taskType, BEGIN, END))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CREATED", "EXECUTING", "PAUSED"})
    void isParticipatingStatus_shouldReturnTrue_whenStatusIsActive(String status) {
        assertThat(FlightTaskConflicts.isParticipatingStatus(status)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUCCESS", "FAILED", "CANCELLED"})
    void isParticipatingStatus_shouldReturnFalse_whenStatusIsTerminal(String status) {
        assertThat(FlightTaskConflicts.isParticipatingStatus(status)).isFalse();
    }

    /**
     * 已挂起任务不占用执行时间窗：平台 {@code CheckConflictStatuses} 不含 Suspended，
     * 冲突在解除挂起时由平台重新校验。
     */
    @Test
    void isParticipatingStatus_shouldReturnFalse_whenTaskIsSuspended() {
        assertThat(FlightTaskConflicts.isParticipatingStatus("SUSPENDED")).isFalse();
    }

    @Test
    void isDeviceOccupyingTask_shouldReturnFalse_whenTaskIsSuspended() {
        assertThat(FlightTaskConflicts.isDeviceOccupyingTask(listWindow("u1", "SUSPENDED", 3, BEGIN, END)))
                .isFalse();
    }

    @Test
    void isParticipatingStatus_shouldReturnFalse_whenStatusIsNull() {
        assertThat(FlightTaskConflicts.isParticipatingStatus(null)).isFalse();
    }

    @Test
    void isImmediateCandidate_shouldReturnTrue_whenImmediateTaskHasDeviceSn() {
        assertThat(FlightTaskConflicts.isImmediateCandidate(window(1, 0L, 0L))).isTrue();
    }

    @Test
    void isImmediateCandidate_shouldReturnFalse_whenCandidateIsNull() {
        assertThat(FlightTaskConflicts.isImmediateCandidate(null)).isFalse();
    }

    @Test
    void isImmediateCandidate_shouldReturnFalse_whenTaskIsScheduled() {
        assertThat(FlightTaskConflicts.isImmediateCandidate(window(3, BEGIN, END))).isFalse();
    }

    @Test
    void isImmediateCandidate_shouldReturnFalse_whenSnIsBlank() {
        TaskWindow candidate = new TaskWindow("", "测试任务", " ", 1, 0L, 0L, 0.0);

        assertThat(FlightTaskConflicts.isImmediateCandidate(candidate)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PREPARING", "QUEUED", "EXECUTING", "PAUSED"})
    void isDeviceOccupyingTask_shouldReturnTrue_whenTaskIsInActiveFlightStatus(String status) {
        assertThat(FlightTaskConflicts.isDeviceOccupyingTask(listWindow("u1", status, 3, BEGIN, END)))
                .isTrue();
    }

    @Test
    void isDeviceOccupyingTask_shouldReturnTrue_whenAnotherImmediateTaskIsCreated() {
        assertThat(FlightTaskConflicts.isDeviceOccupyingTask(listWindow("u1", "CREATED", 1, 0L, 0L)))
                .isTrue();
    }

    @Test
    void isDeviceOccupyingTask_shouldReturnFalse_whenScheduledTaskIsOnlyCreated() {
        assertThat(FlightTaskConflicts.isDeviceOccupyingTask(listWindow("u1", "CREATED", 3, BEGIN, END)))
                .isFalse();
    }

    /**
     * PaaS 列表把单次定时任务回显为 task_type=2（平台默认过滤掉重复父任务），
     * 执行中的 2 是真实在飞的任务，必须视为占用设备。
     */
    @Test
    void isDeviceOccupyingTask_shouldReturnTrue_whenPaasTimedTaskIsExecuting() {
        assertThat(FlightTaskConflicts.isDeviceOccupyingTask(listWindow("u1", "EXECUTING", 2, BEGIN, END)))
                .isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUCCESS", "FAILED", "CANCELLED"})
    void isDeviceOccupyingTask_shouldReturnFalse_whenTaskIsTerminal(String status) {
        assertThat(FlightTaskConflicts.isDeviceOccupyingTask(listWindow("u1", status, 3, BEGIN, END)))
                .isFalse();
    }

    @Test
    void isDeviceOccupyingTask_shouldReturnFalse_whenWindowIsNull() {
        assertThat(FlightTaskConflicts.isDeviceOccupyingTask(null)).isFalse();
    }

    @Test
    void isDeviceOccupyingTask_shouldReturnFalse_whenStatusIsNull() {
        assertThat(FlightTaskConflicts.isDeviceOccupyingTask(listWindow("u1", null, 3, BEGIN, END)))
                .isFalse();
    }

    @Test
    void overlaps_shouldReturnTrue_whenWindowsPartiallyOverlap() {
        assertThat(FlightTaskConflicts.overlaps(BEGIN, END, BEGIN + 600, END + 600)).isTrue();
    }

    @Test
    void overlaps_shouldReturnTrue_whenCandidateContainsExisting() {
        assertThat(FlightTaskConflicts.overlaps(BEGIN, END, BEGIN + 60, END - 60)).isTrue();
    }

    @Test
    void overlaps_shouldReturnTrue_whenWindowsAreIdentical() {
        assertThat(FlightTaskConflicts.overlaps(BEGIN, END, BEGIN, END)).isTrue();
    }

    @Test
    void overlaps_shouldReturnFalse_whenCandidateEndTouchesExistingBegin() {
        assertThat(FlightTaskConflicts.overlaps(BEGIN, END, END, END + 600)).isFalse();
    }

    @Test
    void overlaps_shouldReturnFalse_whenCandidateBeginTouchesExistingEnd() {
        assertThat(FlightTaskConflicts.overlaps(END, END + 600, BEGIN, END)).isFalse();
    }

    @Test
    void overlaps_shouldReturnFalse_whenWindowsAreDisjoint() {
        assertThat(FlightTaskConflicts.overlaps(BEGIN, END, END + 600, END + 1200)).isFalse();
    }

    @Test
    void resolveEndAt_shouldPreferExplicitEndAt_whenItIsAfterBeginAt() {
        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, END, 300.0)).isEqualTo(END);
    }

    @Test
    void resolveEndAt_shouldFallbackToWaylineDuration_whenEndAtIsMissing() {
        long expected = BEGIN + 300L + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, 0L, 300.0)).isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldFallback_whenEndAtIsNotAfterBeginAt() {
        long expected = BEGIN + 300L + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, BEGIN, 300.0)).isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldUseMinimalWindow_whenWaylineDurationUnknown() {
        long expected = BEGIN + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, 0L, 0.0)).isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldReturnMinimalWindow_whenWindowGiven() {
        long expected = BEGIN + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(window(2, BEGIN, 0L))).isEqualTo(expected);
    }

    /**
     * 航线时长来自请求体/平台返回值，属于不可信输入；下面的用例锁定归一化边界，
     * 保证 {@code double → long} 窄化转换只在已知安全区间内发生。
     */
    @Test
    void resolveEndAt_shouldTreatAsUnknown_whenWaylineDurationIsNaN() {
        long expected = BEGIN + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, 0L, Double.NaN)).isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldTreatAsUnknown_whenWaylineDurationIsNegativeInfinity() {
        long expected = BEGIN + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, 0L, Double.NEGATIVE_INFINITY))
                .isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldTreatAsUnknown_whenWaylineDurationIsNegative() {
        long expected = BEGIN + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, 0L, -300.0)).isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldClampToUpperBound_whenWaylineDurationIsPositiveInfinity() {
        long expected = BEGIN + FlightTaskConflicts.MAX_WAYLINE_DURATION_SECONDS
                + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, 0L, Double.POSITIVE_INFINITY))
                .isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldClampToUpperBound_whenWaylineDurationExceedsUpperBound() {
        long expected = BEGIN + FlightTaskConflicts.MAX_WAYLINE_DURATION_SECONDS
                + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, 0L, 1.0E12)).isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldClampToUpperBound_whenWaylineDurationIsMaxDouble() {
        long expected = BEGIN + FlightTaskConflicts.MAX_WAYLINE_DURATION_SECONDS
                + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, 0L, Double.MAX_VALUE)).isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldKeepUpperBound_whenWaylineDurationEqualsUpperBound() {
        long expected = BEGIN + FlightTaskConflicts.MAX_WAYLINE_DURATION_SECONDS
                + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, 0L,
                (double) FlightTaskConflicts.MAX_WAYLINE_DURATION_SECONDS)).isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldTruncate_whenWaylineDurationHasFraction() {
        long expected = BEGIN + 300L + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, 0L, 300.9)).isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldTruncateToZero_whenWaylineDurationIsBelowOneSecond() {
        long expected = BEGIN + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, 0L, 0.5)).isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldSaturateAtLongMax_whenWindowWouldOverflow() {
        long beginAt = Long.MAX_VALUE - 50L;

        assertThat(FlightTaskConflicts.resolveEndAt(beginAt, 0L, 300.0)).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    void resolveEndAt_shouldPreferExplicitEndAt_whenWaylineDurationIsNotFinite() {
        assertThat(FlightTaskConflicts.resolveEndAt(BEGIN, END, Double.NaN)).isEqualTo(END);
    }

    @Test
    void resolveEndAt_shouldTreatAsUnknown_whenWindowWaylineDurationIsNaN() {
        long expected = BEGIN + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(window(2, BEGIN, 0L, Double.NaN)))
                .isEqualTo(expected);
    }

    @Test
    void resolveEndAt_shouldClampToUpperBound_whenWindowWaylineDurationIsInfinite() {
        long expected = BEGIN + FlightTaskConflicts.MAX_WAYLINE_DURATION_SECONDS
                + FlightTaskConflicts.PREFLIGHT_PREPARE_DURATION_SECONDS;

        assertThat(FlightTaskConflicts.resolveEndAt(window(2, BEGIN, 0L, Double.POSITIVE_INFINITY)))
                .isEqualTo(expected);
    }

    /**
     * 平台返回的已有任务时长同样是不可信输入，归一化后不应影响正常的冲突识别。
     */
    @Test
    void findConflictedTaskUuids_shouldStillDetectConflict_whenWaylineDurationIsNotFinite() {
        List<FlightTaskWindow> windows = List.of(
                listWindow("u1", "CREATED", 3, BEGIN, 0L, Double.NaN),
                listWindow("u2", "CREATED", 3, BEGIN, END));

        assertThat(FlightTaskConflicts.findConflictedTaskUuids(windows))
                .containsExactlyInAnyOrder("u1", "u2");
    }

    @Test
    void findConflictedTaskUuids_shouldReturnEmpty_whenWindowsIsNull() {
        assertThat(FlightTaskConflicts.findConflictedTaskUuids(null)).isEmpty();
    }

    @Test
    void findConflictedTaskUuids_shouldReturnEmpty_whenSingleWindow() {
        List<FlightTaskWindow> windows = List.of(listWindow("u1", "CREATED", 3, BEGIN, END));

        assertThat(FlightTaskConflicts.findConflictedTaskUuids(windows)).isEmpty();
    }

    @Test
    void findConflictedTaskUuids_shouldMarkBoth_whenWindowsOverlap() {
        List<FlightTaskWindow> windows = List.of(
                listWindow("u1", "CREATED", 3, BEGIN, 0L),
                listWindow("u2", "CREATED", 3, BEGIN, END));

        assertThat(FlightTaskConflicts.findConflictedTaskUuids(windows))
                .containsExactlyInAnyOrder("u1", "u2");
    }

    @Test
    void findConflictedTaskUuids_shouldMarkAll_whenThreeWindowsShareSameSlot() {
        List<FlightTaskWindow> windows = List.of(
                listWindow("u1", "CREATED", 3, BEGIN, END),
                listWindow("u2", "EXECUTING", 3, BEGIN, END),
                listWindow("u3", "CREATED", 3, BEGIN, END));

        assertThat(FlightTaskConflicts.findConflictedTaskUuids(windows))
                .containsExactlyInAnyOrder("u1", "u2", "u3");
    }

    @Test
    void findConflictedTaskUuids_shouldReturnEmpty_whenWindowsAreAdjacent() {
        List<FlightTaskWindow> windows = List.of(
                listWindow("u1", "CREATED", 3, BEGIN, END),
                listWindow("u2", "CREATED", 3, END, END + 600L));

        assertThat(FlightTaskConflicts.findConflictedTaskUuids(windows)).isEmpty();
    }

    @Test
    void findConflictedTaskUuids_shouldIgnoreNonParticipatingWindows() {
        List<FlightTaskWindow> windows = List.of(
                listWindow("u1", "CREATED", 3, BEGIN, END),
                // 已结束任务不参与比对
                listWindow("u2", "SUCCESS", 3, BEGIN, END),
                // 即时任务无排期窗口，不参与比对
                listWindow("u3", "CREATED", 1, BEGIN, END),
                // 缺少开始时间，无法定位窗口
                listWindow("u4", "CREATED", 3, 0L, END));

        assertThat(FlightTaskConflicts.findConflictedTaskUuids(windows)).isEmpty();
    }

    /**
     * 平台展开出的子任务类型（4=SubTask / 6=ContinuousSubTask）参与已有侧比对。
     *
     * <p>平台在创建父任务（2/5）时把它展开为子任务落库，真正占用设备时间的是 4/6，
     * 因此列表链路返回的冲突任务几乎都是这两个类型。
     */
    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4, 5, 6})
    void findConflictedTaskUuids_shouldMarkBoth_whenExistingTypeParticipates(int taskType) {
        List<FlightTaskWindow> windows = List.of(
                listWindow("u1", "CREATED", taskType, BEGIN, END),
                listWindow("u2", "CREATED", taskType, BEGIN, END));

        assertThat(FlightTaskConflicts.findConflictedTaskUuids(windows))
                .containsExactlyInAnyOrder("u1", "u2");
    }

    /**
     * 回归（PaaS task_type 口径）：平台把单次定时任务回显为 2，
     * 历史实现把 2 当作重复父任务排除，导致所有已排期定时任务都不参与冲突比对。
     */
    @Test
    void findConflictedTaskUuids_shouldMarkBoth_whenExistingTasksArePaasTimedTasks() {
        List<FlightTaskWindow> windows = List.of(
                listWindow("u1", "CREATED", 2, BEGIN, END),
                listWindow("u2", "CREATED", 2, BEGIN, END));

        assertThat(FlightTaskConflicts.findConflictedTaskUuids(windows))
                .containsExactlyInAnyOrder("u1", "u2");
    }

    @Test
    void findConflictedTaskUuids_shouldIgnoreWindow_whenTaskUuidMissing() {
        List<FlightTaskWindow> windows = List.of(
                listWindow(null, "CREATED", 3, BEGIN, END),
                listWindow("u2", "CREATED", 3, BEGIN, END),
                listWindow("u3", "CREATED", 3, BEGIN, END));

        assertThat(FlightTaskConflicts.findConflictedTaskUuids(windows))
                .containsExactlyInAnyOrder("u2", "u3");
    }

    /**
     * 构造定时任务（task_type=3，单次定时）时间窗，航线时长未知。
     */
    private static TaskWindow window(int taskType, long beginAt, long endAt) {
        return window(taskType, beginAt, endAt, 0.0);
    }

    /**
     * 构造定时任务时间窗，显式指定航线时长。
     *
     * @param taskType        任务类型
     * @param beginAt         开始时间
     * @param endAt           结束时间
     * @param waylineDuration 航线预估时长（秒）
     * @return 任务时间窗
     */
    private static TaskWindow window(int taskType, long beginAt, long endAt, double waylineDuration) {
        return new TaskWindow("task-uuid", "测试任务", "SN001", taskType, beginAt, endAt, waylineDuration);
    }

    /**
     * 构造列表用的任务时间窗，航线时长未知。
     *
     * @param taskUuid 任务 UUID
     * @param status   任务状态
     * @param taskType 任务类型
     * @param beginAt  开始时间
     * @param endAt    结束时间
     * @return 任务时间窗
     */
    private static FlightTaskWindow listWindow(String taskUuid, String status, int taskType,
                                               long beginAt, long endAt) {
        return listWindow(taskUuid, status, taskType, beginAt, endAt, 0.0);
    }

    /**
     * 构造列表用的任务时间窗，显式指定航线时长。
     *
     * @param taskUuid        任务 UUID
     * @param status          任务状态
     * @param taskType        任务类型
     * @param beginAt         开始时间
     * @param endAt           结束时间
     * @param waylineDuration 航线预估时长（秒）
     * @return 任务时间窗
     */
    private static FlightTaskWindow listWindow(String taskUuid, String status, int taskType,
                                               long beginAt, long endAt, double waylineDuration) {
        return new FlightTaskWindow(taskUuid, "测试任务", "SN001", status, taskType,
                beginAt, endAt, waylineDuration);
    }
}
