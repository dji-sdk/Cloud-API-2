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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.dji.fh.feature.terra.dto.ImageryCoverageDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * ImageryCoverageCalculator 单元测试 — 覆盖 tiles-list 到覆盖范围的计算.
 *
 * @author DJI DevKit Team
 */
class ImageryCoverageCalculatorTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static Optional<ImageryCoverageDto> calc(final String json) throws Exception {
        return ImageryCoverageCalculator.fromTilesList(JSON.readTree(json));
    }

    @Test
    void fromTilesList_shouldUseLowestZoomTile_whenMultipleZoomsPresent() throws Exception {
        // 取自 210 环境模型 1716：z12 一块瓦片，z13 一块，最大到 z20
        String json = "{\"data\":{\"tiles_list\":{"
                + "\"12\":{\"3344\":[{\"begin_y\":1784,\"end_y\":1784}]},"
                + "\"13\":{\"6689\":[{\"begin_y\":3568,\"end_y\":3568}]},"
                + "\"20\":{\"856259\":[{\"begin_y\":456738,\"end_y\":456739}]}}}}";

        ImageryCoverageDto dto = calc(json).orElseThrow();

        assertThat(dto.minZoom()).isEqualTo(12);
        assertThat(dto.maxZoom()).isEqualTo(20);
        // z12 x=3344 → 西边缘约 113.906°E，东边缘约 113.994°E；y=1784 → 约 22.594°N（深圳一带）
        assertThat(dto.west()).isCloseTo(113.9063, within(0.001));
        assertThat(dto.east()).isCloseTo(113.9941, within(0.001));
        assertThat(dto.north()).isCloseTo(22.594, within(0.005));
        assertThat(dto.south()).isLessThan(dto.north());
    }

    @Test
    void fromTilesList_shouldSpanAllColumnsAndRows_whenLowestZoomHasMany() throws Exception {
        String json = "{\"data\":{\"tiles_list\":{\"17\":{"
                + "\"107032\":[{\"begin_y\":57092,\"end_y\":57093}],"
                + "\"107033\":[{\"begin_y\":57092,\"end_y\":57092}]}}}}";

        ImageryCoverageDto dto = calc(json).orElseThrow();

        assertThat(dto.minZoom()).isEqualTo(17);
        assertThat(dto.maxZoom()).isEqualTo(17);
        assertThat(dto.east()).isGreaterThan(dto.west());
        assertThat(dto.north()).isGreaterThan(dto.south());
    }

    @Test
    void fromTilesList_shouldReturnEmpty_whenTilesListMissingOrEmpty() throws Exception {
        assertThat(calc("{\"data\":{}}")).isEmpty();
        assertThat(calc("{\"data\":{\"tiles_list\":{}}}")).isEmpty();
        assertThat(ImageryCoverageCalculator.fromTilesList(null)).isEmpty();
    }
}
