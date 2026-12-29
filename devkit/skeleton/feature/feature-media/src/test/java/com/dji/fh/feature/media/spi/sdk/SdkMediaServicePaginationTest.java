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

package com.dji.fh.feature.media.spi.sdk;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link SdkMediaService#computeHasMore(int, int, int)} 分页判据单元测试。
 *
 * <p>复现 HYAPP-203337：总数 107、每页 50 时，第 2 页（startIndex=50）仍有 7 条
 * 剩余，hasMore 必须为 true，否则前端「下一页」被禁用，尾页数据不可达。
 *
 * @author DJI DevKit Team
 */
@DisplayName("SdkMediaService hasMore 分页判据")
class SdkMediaServicePaginationTest {

    @Test
    @DisplayName("总数 107、每页 50，第 2 页仍有余量时返回 true（复现 HYAPP-203337）")
    void computeHasMore_shouldReturnTrue_whenMoreRecordsRemain() {
        assertTrue(SdkMediaService.computeHasMore(50, 50, 107));
    }

    @Test
    @DisplayName("总数 107、第 3 页（startIndex=100）已到末页时返回 false")
    void computeHasMore_shouldReturnFalse_whenOnLastPage() {
        assertFalse(SdkMediaService.computeHasMore(100, 7, 107));
    }

    @Test
    @DisplayName("总数恰好等于页大小且只有一页时返回 false")
    void computeHasMore_shouldReturnFalse_whenTotalEqualsPageSize() {
        assertFalse(SdkMediaService.computeHasMore(0, 50, 50));
    }

    @Test
    @DisplayName("总数为 0 时返回 false")
    void computeHasMore_shouldReturnFalse_whenTotalIsZero() {
        assertFalse(SdkMediaService.computeHasMore(0, 0, 0));
    }

    @Test
    @DisplayName("77 条每页 20：第 3 页（startIndex=40）返回 true")
    void computeHasMore_shouldReturnTrue_whenTotal77Page20AtStart40() {
        assertTrue(SdkMediaService.computeHasMore(40, 20, 77));
    }

    @Test
    @DisplayName("77 条每页 20：第 4 页（startIndex=60，仅 17 条）返回 false")
    void computeHasMore_shouldReturnFalse_whenTotal77Page20AtStart60() {
        assertFalse(SdkMediaService.computeHasMore(60, 17, 77));
    }

    @Test
    @DisplayName("本页返回不足页大小但仍有剩余时返回 true")
    void computeHasMore_shouldReturnTrue_whenShortPageButRecordsRemain() {
        assertTrue(SdkMediaService.computeHasMore(50, 40, 107));
    }
}
