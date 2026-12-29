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


package com.dji.fh.feature.terra.dto;

/**
 * 二维正射影像的瓦片金字塔覆盖范围，供前端以 XYZ 影像图层加载并飞到对应区域.
 *
 * @param minZoom 最小缩放级别（有瓦片的最低一级）
 * @param maxZoom 最大缩放级别
 * @param west    西边界（经度，度）
 * @param south   南边界（纬度，度）
 * @param east    东边界（经度，度）
 * @param north   北边界（纬度，度）
 */
public record ImageryCoverageDto(
        int minZoom,
        int maxZoom,
        double west,
        double south,
        double east,
        double north
) { }
