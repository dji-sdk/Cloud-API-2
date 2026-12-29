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

package com.dji.fh.feature.flightarea.model;

import java.util.Map;

/**
 * 更新飞行区域请求体。至少需要 name、status 或 content 之一。
 *
 * @param name    新名称（可选）
 * @param status  新启用状态（可选）
 * @param content 新 GeoJSON 内容（可选）
 */
public record UpdateFlightAreaRequest(
        String name,
        FlightAreaStatus status,
        Map<String, Object> content
) {}
