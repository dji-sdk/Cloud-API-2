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

import com.dji.fh.feature.dashboard.spi.FlightTaskConflictService.TaskWindow;
import com.dji.fh.feature.dashboard.spi.FlightTaskQueryService.FlightTaskWindow;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 飞行任务时间窗冲突判定工具。
 *
 * <p>判定语义对齐平台 es-task-management 的冲突引擎（重叠谓词取自
 * {@code CheckConflictsWithTimeSlop}，参与比对的任务范围对齐
 * {@code WaitingTasks} × {@code CheckConflictStatuses}）：
 *
 * <ul>
 *   <li>重叠：{@code beginAt < 已有任务.endAt && endAt > 已有任务.beginAt}（半开区间，边界相接不算冲突）</li>
 *   <li>同设备：{@code sn} 相同</li>
 *   <li>状态 ∈ {CREATED, EXECUTING, PAUSED}</li>
 *   <li>类型：候选侧与已有侧取值范围不同，见 {@link #CANDIDATE_TASK_TYPES} / {@link #EXISTING_TASK_TYPES}</li>
 * </ul>
 *
 * @author DJI DevKit Team
 */
public final class FlightTaskConflicts {

    /**
     * 任务执行准备时长（秒），对齐平台 es-task-management 的 {@code preflight_prepare_duration}。
     *
     * <p>平台侧 {@code estimateDuration(d) = int(d) + PreFlightPrepareDuration}，
     * 客户端未提供航线时长时窗口为 {@code [beginAt, beginAt + 100]}。
     */
    public static final long PREFLIGHT_PREPARE_DURATION_SECONDS = 100L;

    /**
     * 航线时长上界（秒，24 小时）。
     *
     * <p>航线时长来自请求体或平台返回值，属于不可信输入；正常航线远短于该上界，
     * 超过即视为异常数据并钳制到上界，避免窗口被撑到荒谬长度。
     */
    static final long MAX_WAYLINE_DURATION_SECONDS = 86_400L;

    /**
     * 参与冲突比对的<b>候选任务</b>类型：BFF 可产出范围内的一切非立即任务。
     *
     * <p>PaaS 创建协议仅接受 {@code task_type} 1（立即）/ 2（条件任务，平台落库为单次定时），
     * 见 es-task-management {@code isValidPaasTaskType}（HYAPP-198438）。BFF 只能产出 2 这一种
     * 定时类候选，其余取值在创建入口即被拦截。
     */
    public static final Set<Integer> CANDIDATE_TASK_TYPES = Set.of(2);

    /**
     * 参与冲突比对的<b>已有任务</b>类型，对齐 es-task-management
     * {@code ComputeConflictTaskTypes = {3, 4, 5, 6}}，并补上 PaaS 回显口径的 2。
     *
     * <p>PaaS 列表接口把落库的单次定时任务（SaaS 3）回显为 {@code task_type=2}
     * （{@code convertTaskToSDKDetail}，HYAPP-198287），因此 2 在这里代表真实的定时任务，
     * 不是重复规则父任务：平台列表默认分支为 {@code task_type <> RepeatedTask}，父任务不会返回。
     * 保留 3 以兼容不做回显翻译的平台版本。
     */
    public static final Set<Integer> EXISTING_TASK_TYPES = Set.of(2, 3, 4, 5, 6);

    /**
     * 参与冲突比对的任务状态（对齐平台 {@code CheckConflictStatuses} 在本链路可表达的取值）。
     *
     * <p>SUSPENDED（平台 6）有意不在其中：平台 {@code CheckConflictStatuses} 不含 Suspended，
     * 挂起任务不占用执行时间窗，冲突在解除挂起时由平台重新校验。
     */
    private static final Set<String> CONFLICT_STATUSES = Set.of("CREATED", "EXECUTING", "PAUSED");

    /** 立即任务类型标识：创建后自动下发、没有排期时间窗 */
    public static final int TASK_TYPE_IMMEDIATE = 1;

    /**
     * 立即任务创建时视为「设备已被占用」的任务状态：准备中 / 起飞排队中 / 执行中 / 已暂停。
     *
     * <p>这些状态下无人机已进入起飞或飞行流程，此时再下发立即任务会与已有任务抢占设备。
     * 这里的「已暂停」仅指飞行中暂停（平台 3）；已挂起（SUSPENDED，平台 6）的任务未执行，不占用设备。
     */
    public static final Set<String> DEVICE_OCCUPIED_STATUSES =
            Set.of("PREPARING", "QUEUED", "EXECUTING", "PAUSED");

    /**
     * 立即任务创建时，「已下发但尚未起飞」的同设备立即任务同样视为占用设备。
     *
     * <p>立即任务创建后会短暂停留在待开始（CREATED）再由平台拉起；
     * 若不把这段窗口计入占用，连续创建两条立即任务仍可能双双通过校验后互相抢占。
     * 仅对立即任务类型生效，不牵连定时任务——定时任务在 CREATED 时可能只是未来排期。
     */
    private static final String STATUS_CREATED = "CREATED";

    private FlightTaskConflicts() {
        // 工具类，禁止实例化
    }

    /**
     * 判断候选任务是否为立即任务。
     *
     * <p>立即任务没有排期时间窗，不能用区间重叠判定冲突，改用「设备当前是否被占用」判定。
     *
     * @param window 候选任务时间窗
     * @return 立即任务且设备 SN 有效时返回 true
     */
    public static boolean isImmediateCandidate(TaskWindow window) {
        return window != null
                && window.taskType() == TASK_TYPE_IMMEDIATE
                && window.sn() != null
                && !window.sn().isBlank();
    }

    /**
     * 判断已有任务是否占用设备（供立即任务创建前的前置校验使用）。
     *
     * <p>判定规则：
     * <ul>
     *   <li>状态属于 {@link #DEVICE_OCCUPIED_STATUSES} 时占用设备（不区分任务类型：
     *       PaaS 回显的 type=2 是真实定时任务，执行中同样占用设备）；</li>
     *   <li>同设备上另一条立即任务处于待开始（CREATED）时同样占用设备，
     *       用于堵住连续创建立即任务时互相抢占的窗口。</li>
     * </ul>
     *
     * @param window 已有任务时间窗
     * @return 占用设备返回 true
     */
    public static boolean isDeviceOccupyingTask(FlightTaskWindow window) {
        if (window == null || window.status() == null) {
            return false;
        }
        if (DEVICE_OCCUPIED_STATUSES.contains(window.status())) {
            return true;
        }
        return window.taskType() == TASK_TYPE_IMMEDIATE && STATUS_CREATED.equals(window.status());
    }

    /**
     * 判断候选任务是否需要参与「时间窗重叠」比对。
     *
     * <p>即时任务（task_type=1）随下发立即执行、无排期时间窗，不走本方法，
     * 改由 {@link #isImmediateCandidate(TaskWindow)} + {@link #isDeviceOccupyingTask(FlightTaskWindow)}
     * 做设备占用判定；缺少开始时间的定时任务无法定位窗口，同样跳过。
     *
     * @param window 候选任务时间窗
     * @return 需要比对返回 true
     */
    public static boolean isComparableCandidate(TaskWindow window) {
        return window != null
                && CANDIDATE_TASK_TYPES.contains(window.taskType())
                && window.beginAt() > 0
                && window.sn() != null
                && !window.sn().isBlank();
    }

    /**
     * 判断任务状态是否参与冲突比对。
     *
     * @param status 任务状态字符串
     * @return 参与比对返回 true
     */
    public static boolean isParticipatingStatus(String status) {
        return status != null && CONFLICT_STATUSES.contains(status);
    }

    /**
     * 判断两个时间窗是否重叠（半开区间）。
     *
     * <p>谓词与平台 {@code CheckConflictsWithTimeSlop} 一致：
     * 前一任务 {@code endAt} 恰好等于后一任务 {@code beginAt} 时视为不冲突。
     *
     * @param beginAt      候选任务开始时间（Unix 秒）
     * @param endAt        候选任务结束时间（Unix 秒）
     * @param otherBeginAt 已有任务开始时间（Unix 秒）
     * @param otherEndAt   已有任务结束时间（Unix 秒）
     * @return 重叠返回 true
     */
    public static boolean overlaps(long beginAt, long endAt, long otherBeginAt, long otherEndAt) {
        return beginAt < otherEndAt && endAt > otherBeginAt;
    }

    /**
     * 解析任务的实际结束时间，航线时长未知时退化为 100 秒下限窗口。
     *
     * <p>窗口长度与平台一致取 {@code int(waylineDuration) + 100}；
     * 航线时长未知时退化为 {@value #PREFLIGHT_PREPARE_DURATION_SECONDS} 秒。
     * 该退化值是「下限」而非「保守上限」：当航线实际执行时长明显长于 100 秒时，
     * 冲突校验会因窗口过短而漏判与后续任务的重叠，方向是漏判而非误判。
     * 之所以仍不采用闭区间判定，是为了避免窗口长度为 0 时连显而易见的
     * 完全重叠都判不出来——即在无法获知真实时长的前提下取一个尽量不坏的下限。
     *
     * <p><b>与平台的 1 秒偏差（编辑路径，已知且有意保留）</b>：平台的
     * {@code estimateDuration(d) = int(d) + preflight_prepare_duration(100)}，其中
     * {@code int()} 是截断而非四舍五入；SDK 用 {@code -1.0} 作为「未设置」哨兵，
     * 因此编辑路径（{@code EditTaskReq} 无 waylineDuration setter，BFF 只能按未知处理）
     * 在平台侧实际算出 {@code int(-1.0) + 100 = 99} 秒窗口，而此处按
     * {@code 0 + 100 = 100} 秒计算。差值为 1 秒且方向保守（BFF 窗口略长），
     * 只会让边界相邻的任务被多算入冲突、不会漏判，故不做对齐。
     *
     * <p><b>不可信输入</b>：{@code waylineDuration} 可能来自请求体或平台返回值，取值不受本服务控制。
     * 因此先经 {@link #sanitizeWaylineDurationSeconds(double)} 归一化再参与运算：非有限值与负数
     * 一律按「未知」处理（0 秒），超过 {@value #MAX_WAYLINE_DURATION_SECONDS} 秒的值钳制到上界，
     * 避免 {@code double → long} 窄化转换在 {@code NaN} / {@code ±Infinity} / 超大值上产生
     * 无意义的窗口（如 {@code +Infinity} 直接转成 {@link Long#MAX_VALUE} 后与开始时间相加溢出）。
     * 对合法的非负有限值，归一化不做任何取整，仍保持与平台一致的截断语义。
     *
     * <p>末端的时长累加采用饱和加法，{@code beginAt} 过大时把结束时间钳到
     * {@link Long#MAX_VALUE} 而不是回绕成负数。
     *
     * @param beginAt         开始时间（Unix 秒）
     * @param endAt           结束时间（Unix 秒），未知时为 0
     * @param waylineDuration 航线预估时长（秒），未知时为 0
     * @return 实际用于比对的结束时间（Unix 秒）
     */
    public static long resolveEndAt(long beginAt, long endAt, double waylineDuration) {
        if (endAt > beginAt) {
            return endAt;
        }
        long durationSeconds = sanitizeWaylineDurationSeconds(waylineDuration);
        return addSaturated(beginAt, durationSeconds + PREFLIGHT_PREPARE_DURATION_SECONDS);
    }

    /**
     * 把不可信的航线时长归一化为可用于计算的秒数。
     *
     * <p>归一化规则：{@code NaN}、负值、负无穷一律视为「未提供」，返回 0；
     * 正无穷与超过 {@value #MAX_WAYLINE_DURATION_SECONDS} 秒的值钳制到上界；
     * 其余值按截断（与平台 {@code int()} 语义一致）取整。
     *
     * <p>这正是 {@code double → long} 窄化转换的安全边界：只有落在
     * {@code (0, MAX_WAYLINE_DURATION_SECONDS)} 区间内的值会走到转换语句。
     *
     * @param rawDuration 原始航线时长（秒）
     * @return 归一化后的时长（秒），范围 {@code [0, MAX_WAYLINE_DURATION_SECONDS]}
     */
    private static long sanitizeWaylineDurationSeconds(double rawDuration) {
        if (Double.isNaN(rawDuration) || rawDuration <= 0.0D) {
            return 0L;
        }
        if (rawDuration >= MAX_WAYLINE_DURATION_SECONDS) {
            return MAX_WAYLINE_DURATION_SECONDS;
        }
        return (long) rawDuration;
    }

    /**
     * 非负时长相加，溢出时饱和到 {@link Long#MAX_VALUE}。
     *
     * @param baseSeconds     基准时间（Unix 秒）
     * @param windowSeconds   窗口长度（秒），调用方保证非负
     * @return 相加结果，溢出时返回 {@link Long#MAX_VALUE}
     */
    private static long addSaturated(long baseSeconds, long windowSeconds) {
        if (baseSeconds > Long.MAX_VALUE - windowSeconds) {
            return Long.MAX_VALUE;
        }
        return baseSeconds + windowSeconds;
    }

    /**
     * 解析候选任务的实际结束时间。
     *
     * @param window 候选任务时间窗
     * @return 实际用于比对的结束时间（Unix 秒）
     */
    public static long resolveEndAt(TaskWindow window) {
        return resolveEndAt(window.beginAt(), window.endAt(), window.waylineDuration());
    }

    /**
     * 在单个设备的任务时间窗集合中找出已存在执行时间冲突的任务 UUID。
     *
     * <p>供任务列表标识使用：先按 {@link #isParticipatingStatus} 与
     * {@link #EXISTING_TASK_TYPES} 收窄参与比对的范围，再两两比对。
     * 与建单闸门不同，此处没有「候选任务」，冲突只发生在集合内部，
     * 因此互相重叠的一组任务会被全部标记。
     *
     * @param windows 同一设备的全部任务时间窗
     * @return 存在冲突的任务 UUID 集合（可变集合，无冲突时为空）
     */
    public static Set<String> findConflictedTaskUuids(List<FlightTaskWindow> windows) {
        Set<String> conflictedUuids = new HashSet<>();
        if (windows == null || windows.isEmpty()) {
            return conflictedUuids;
        }

        List<FlightTaskWindow> participants = windows.stream()
                .filter(window -> window.taskUuid() != null)
                .filter(window -> isParticipatingStatus(window.status()))
                .filter(window -> EXISTING_TASK_TYPES.contains(window.taskType()))
                .filter(window -> window.beginAt() > 0)
                .toList();

        for (int i = 0; i < participants.size(); i++) {
            for (int j = i + 1; j < participants.size(); j++) {
                FlightTaskWindow first = participants.get(i);
                FlightTaskWindow second = participants.get(j);
                if (overlaps(first.beginAt(), resolveEndAt(first),
                        second.beginAt(), resolveEndAt(second))) {
                    conflictedUuids.add(first.taskUuid());
                    conflictedUuids.add(second.taskUuid());
                }
            }
        }
        return conflictedUuids;
    }

    /**
     * 解析已有任务的实际结束时间。
     *
     * @param window 已有任务时间窗
     * @return 实际用于比对的结束时间（Unix 秒）
     */
    public static long resolveEndAt(FlightTaskWindow window) {
        return resolveEndAt(window.beginAt(), window.endAt(), window.waylineDuration());
    }
}
