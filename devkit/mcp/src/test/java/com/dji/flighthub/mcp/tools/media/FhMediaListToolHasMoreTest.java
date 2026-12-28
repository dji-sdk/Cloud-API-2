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

package com.dji.flighthub.mcp.tools.media;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link FhMediaListTool#computeHasMore(int, int, int)} 分页判据单元测试。
 *
 * <p>复现 HYAPP-203337：总数 107、每页 50 时，第 2 页（startIndex=50）仍有剩余数据，
 * has_more 必须为 true。
 *
 * @author DJI FlightHub SDK Team
 */
@DisplayName("FhMediaListTool has_more 分页判据")
class FhMediaListToolHasMoreTest {

    @Test
    @DisplayName("总数 107、每页 50，第 2 页仍有余量时返回 true（复现 HYAPP-203337）")
    void computeHasMore_shouldReturnTrue_whenMoreRecordsRemain() {
        assertTrue(FhMediaListTool.computeHasMore(50, 50, 107));
    }

    @Test
    @DisplayName("总数 107、第 3 页已到末页时返回 false")
    void computeHasMore_shouldReturnFalse_whenOnLastPage() {
        assertFalse(FhMediaListTool.computeHasMore(100, 7, 107));
    }

    @Test
    @DisplayName("总数恰好等于页大小且只有一页时返回 false")
    void computeHasMore_shouldReturnFalse_whenTotalEqualsPageSize() {
        assertFalse(FhMediaListTool.computeHasMore(0, 50, 50));
    }

    @Test
    @DisplayName("总数为 0 时返回 false")
    void computeHasMore_shouldReturnFalse_whenTotalIsZero() {
        assertFalse(FhMediaListTool.computeHasMore(0, 0, 0));
    }

    @Test
    @DisplayName("本页返回不足页大小但仍有剩余时返回 true")
    void computeHasMore_shouldReturnTrue_whenShortPageButRecordsRemain() {
        assertTrue(FhMediaListTool.computeHasMore(50, 40, 107));
    }
}
