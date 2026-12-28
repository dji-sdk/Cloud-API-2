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


package com.dji.fh.feature.terra;

import com.dji.fh.feature.terra.dto.ImageryCoverageDto;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;

/**
 * 由平台网关 {@code tiles-list} 响应计算二维影像的覆盖范围.
 *
 * <p>响应结构：{@code data.tiles_list = {"<z>": {"<x>": [{"begin_y":..,"end_y":..}]}}}，
 * 瓦片为 XYZ 方案（y 自北向南递增），Web 墨卡托投影。以最低缩放级别的瓦片范围作为覆盖范围。
 *
 * @author DJI DevKit Team
 */
final class ImageryCoverageCalculator {

    /** 经度全周角（度）. */
    private static final double FULL_LONGITUDE_DEGREES = 360.0;

    /** 经度起点（度）. */
    private static final double LONGITUDE_ORIGIN = -180.0;

    private ImageryCoverageCalculator() {
    }

    /**
     * 计算覆盖范围.
     *
     * @param root 网关返回的整个 JSON
     * @return 覆盖范围；缺少 tiles_list 或为空时返回 empty
     */
    static Optional<ImageryCoverageDto> fromTilesList(final JsonNode root) {
        JsonNode tilesList = root == null ? null : root.path("data").path("tiles_list");
        if (tilesList == null || !tilesList.isObject() || tilesList.isEmpty()) {
            return Optional.empty();
        }
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        Iterator<String> zooms = tilesList.fieldNames();
        while (zooms.hasNext()) {
            int zoom = Integer.parseInt(zooms.next());
            lowest = Math.min(lowest, zoom);
            highest = Math.max(highest, zoom);
        }
        final int minZoom = lowest;
        final int maxZoom = highest;
        return boundsAtZoom(tilesList.path(String.valueOf(minZoom)), minZoom)
                .map(b -> new ImageryCoverageDto(minZoom, maxZoom, b[0], b[1], b[2], b[3]));
    }

    private static Optional<double[]> boundsAtZoom(final JsonNode columns, final int zoom) {
        long minX = Long.MAX_VALUE;
        long maxX = Long.MIN_VALUE;
        long minY = Long.MAX_VALUE;
        long maxY = Long.MIN_VALUE;
        Iterator<Map.Entry<String, JsonNode>> it = columns.fields();
        while (it.hasNext()) {
            Map.Entry<String, JsonNode> column = it.next();
            long x = Long.parseLong(column.getKey());
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            for (JsonNode range : column.getValue()) {
                minY = Math.min(minY, range.path("begin_y").asLong(Long.MAX_VALUE));
                maxY = Math.max(maxY, range.path("end_y").asLong(Long.MIN_VALUE));
            }
        }
        if (minX == Long.MAX_VALUE || minY == Long.MAX_VALUE || maxY == Long.MIN_VALUE) {
            return Optional.empty();
        }
        double west = tileToLongitude(minX, zoom);
        double east = tileToLongitude(maxX + 1, zoom);
        double north = tileToLatitude(minY, zoom);
        double south = tileToLatitude(maxY + 1, zoom);
        return Optional.of(new double[] {west, south, east, north});
    }

    /** 瓦片列号对应的西边缘经度（度）. */
    static double tileToLongitude(final long x, final int zoom) {
        return x / Math.pow(2, zoom) * FULL_LONGITUDE_DEGREES + LONGITUDE_ORIGIN;
    }

    /** 瓦片行号对应的北边缘纬度（度），Web 墨卡托 XYZ. */
    static double tileToLatitude(final long y, final int zoom) {
        double n = Math.PI - 2.0 * Math.PI * y / Math.pow(2, zoom);
        return Math.toDegrees(Math.atan(Math.sinh(n)));
    }
}
