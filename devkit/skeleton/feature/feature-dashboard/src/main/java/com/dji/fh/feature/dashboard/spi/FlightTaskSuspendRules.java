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

import java.util.Set;

/**
 * 飞行任务「挂起 / 解除挂起」能力判定，逐条对齐平台 es-task-management 状态机。
 *
 * <p>平台约束（{@code app/model/po/task.go} / {@code app/service/task.go}）：
 * <ul>
 *   <li>挂起白名单 {@code SuspendableStatuses = {Waiting(0), Preparing(9)}}——
 *       <b>只有尚未开始执行的任务</b>能通过状态接口挂起；</li>
 *   <li>解除挂起白名单 {@code {Suspended(6)}}——飞行中暂停（Paused(3)）不在其列。</li>
 * </ul>
 *
 * <p>因此执行中（2）的任务调用挂起接口必然返回 {@code 219015 task status can not update}
 * （HYAPP-201219）。前端不再自行推断，改由本类计算能力标记下发，避免展示必失败的按钮。
 *
 * <p>飞行中暂停/恢复属于另一条链路（{@code Drone.getFlightTaskControlModule()}），
 * 不属于本判定范围。
 *
 * @author DJI DevKit Team
 */
public final class FlightTaskSuspendRules {

    /** 展示状态：待执行（平台 Waiting=0），可挂起。 */
    private static final String STATUS_CREATED = "CREATED";

    /** 展示状态：准备中（平台 Preparing=9），可挂起。 */
    private static final String STATUS_PREPARING = "PREPARING";

    /** 展示状态：已挂起（平台 Suspended=6），可解除挂起。 */
    private static final String STATUS_SUSPENDED = "SUSPENDED";

    /** 平台允许挂起的任务状态（对齐 {@code SuspendableStatuses}）。 */
    private static final Set<String> SUSPENDABLE_STATUSES = Set.of(STATUS_CREATED, STATUS_PREPARING);

    private FlightTaskSuspendRules() {
    }

    /**
     * 判断任务当前是否允许挂起。
     *
     * @param status 任务展示状态
     * @return 状态为待执行或准备中时返回 true
     */
    public static boolean canSuspend(String status) {
        return status != null && SUSPENDABLE_STATUSES.contains(status);
    }

    /**
     * 判断任务当前是否允许解除挂起。
     *
     * @param status 任务展示状态
     * @return 状态为已挂起时返回 true
     */
    public static boolean canResume(String status) {
        return STATUS_SUSPENDED.equals(status);
    }
}
