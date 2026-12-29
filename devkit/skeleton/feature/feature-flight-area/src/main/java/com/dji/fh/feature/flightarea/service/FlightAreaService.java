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

import com.dji.fh.feature.flightarea.model.CreateFlightAreaRequest;
import com.dji.fh.feature.flightarea.model.FlightAreaItem;
import com.dji.fh.feature.flightarea.model.FlightAreaListRequest;
import com.dji.fh.feature.flightarea.model.UpdateFlightAreaRequest;

import java.util.List;
import java.util.Optional;

/**
 * 飞行区域服务契约。
 *
 * <p>默认实现 {@link JpaFlightAreaService} 使用本地数据库，在未提供其他实现时生效（如 Mock 模式）；
 * SDK 模式下由 {@code SdkFlightAreaService} 顶替，以底座为唯一数据源。
 *
 * @author DJI DevKit Team
 */
public interface FlightAreaService {

    /**
     * 查询飞行区域列表。
     *
     * @param req 筛选与分页条件
     * @return 区域列表
     */
    List<FlightAreaItem> list(FlightAreaListRequest req);

    /**
     * 创建飞行区域。
     *
     * @param req 创建请求
     * @return 创建后的区域
     */
    FlightAreaItem create(CreateFlightAreaRequest req);

    /**
     * 更新飞行区域。
     *
     * @param id  区域 ID
     * @param req 更新请求（字段为 null 表示不修改）
     * @return 更新后的区域；区域不存在时为空
     */
    Optional<FlightAreaItem> update(String id, UpdateFlightAreaRequest req);

    /**
     * 删除飞行区域。
     *
     * @param id 区域 ID
     * @return 删除成功返回 true；区域不存在返回 false（其他失败应抛异常，不得以 false 表示）
     */
    boolean delete(String id);

    /**
     * 当前数据源是否支持修改启用状态。
     *
     * @return 支持返回 true
     */
    boolean isStatusEditable();
}
