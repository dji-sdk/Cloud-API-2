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

package com.dji.fh.feature.wayline.spi.sdk;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * {@link MediaFolderResolver} 单元测试（HYAPP-220269：媒体 filePath 为多级文件夹路径）。
 *
 * @author DJI DevKit Team
 */
class MediaFolderResolverTest {

    // ── parsePath ──

    @Test
    void parsePath_shouldReturnSingleSegment_whenLegacyPureNumber() {
        assertThat(MediaFolderResolver.parsePath("265")).containsExactly(265);
    }

    @Test
    void parsePath_shouldReturnAllSegments_whenMultiLevelPath() {
        assertThat(MediaFolderResolver.parsePath("165/1274/1275/1276"))
                .containsExactly(165, 1274, 1275, 1276);
    }

    @Test
    void parsePath_shouldTolerateLeadingAndTrailingSeparator() {
        assertThat(MediaFolderResolver.parsePath("/165/1262/1263/"))
                .containsExactly(165, 1262, 1263);
    }

    @Test
    void parsePath_shouldReturnEmpty_whenNullOrBlank() {
        assertThat(MediaFolderResolver.parsePath(null)).isEmpty();
        assertThat(MediaFolderResolver.parsePath("  ")).isEmpty();
    }

    @Test
    void parsePath_shouldReturnEmpty_whenSegmentNotNumeric() {
        assertThat(MediaFolderResolver.parsePath("wayline-abc")).isEmpty();
        assertThat(MediaFolderResolver.parsePath("165/abc/1263")).isEmpty();
        assertThat(MediaFolderResolver.parsePath("165//1263")).isEmpty();
    }

    @Test
    void parsePath_shouldReturnEmpty_whenSegmentOverflowsInt() {
        assertThat(MediaFolderResolver.parsePath("165/99999999999")).isEmpty();
    }

    // ── resolveCommonFolder ──

    @Test
    void resolveCommonFolder_shouldReturnNoPhoto_whenNoPaths() {
        MediaFolderResult result = MediaFolderResolver.resolveCommonFolder(Map.of(), 0);

        assertThat(result.isAvailable()).isFalse();
        assertThat(result.unavailableReason()).isEqualTo(MediaFolderResolver.REASON_NO_PHOTO);
        assertThat(result.photoCount()).isZero();
    }

    @Test
    void resolveCommonFolder_shouldReturnPathUnrecognized_whenAllPathsInvalid() {
        MediaFolderResult result = MediaFolderResolver.resolveCommonFolder(
                Map.of("wayline-abc", 3), 3);

        assertThat(result.isAvailable()).isFalse();
        assertThat(result.unavailableReason())
                .isEqualTo(MediaFolderResolver.REASON_PATH_UNRECOGNIZED);
        assertThat(result.photoCount()).isEqualTo(3);
    }

    @Test
    void resolveCommonFolder_shouldReturnLegacyFolder_whenSinglePureNumber() {
        MediaFolderResult result = MediaFolderResolver.resolveCommonFolder(Map.of("265", 1), 42);

        assertThat(result.folderId()).isEqualTo(265);
        // 扫描未覆盖全部照片时以平台 total 为准
        assertThat(result.photoCount()).isEqualTo(42);
    }

    @Test
    void resolveCommonFolder_shouldReturnLeaf_whenAllPhotosInSameFolder() {
        MediaFolderResult result = MediaFolderResolver.resolveCommonFolder(
                Map.of("165/1262/1263", 8), 8);

        assertThat(result.folderId()).isEqualTo(1263);
        assertThat(result.photoCount()).isEqualTo(8);
        assertThat(result.unavailableReason()).isNull();
    }

    @Test
    void resolveCommonFolder_shouldReturnCommonParent_whenPhotosSpanSubfolders() {
        // 实测：8 张在 1275，2 张在 1275/1276 → 应取共同父目录 1275，覆盖全部 10 张
        Map<String, Integer> paths = new LinkedHashMap<>();
        paths.put("165/1274/1275", 8);
        paths.put("165/1274/1275/1276", 2);

        MediaFolderResult result = MediaFolderResolver.resolveCommonFolder(paths, 10);

        assertThat(result.folderId()).isEqualTo(1275);
        assertThat(result.photoCount()).isEqualTo(10);
    }

    @Test
    void resolveCommonFolder_shouldFallbackToDominantLeaf_whenOnlyRootIsCommon() {
        // 共同前缀只剩根目录 165，选根会把整个项目照片拿去重建，必须退化为照片最多的叶子目录
        Map<String, Integer> paths = new LinkedHashMap<>();
        paths.put("165/1262/1263", 3);
        paths.put("165/1319/1320", 7);

        MediaFolderResult result = MediaFolderResolver.resolveCommonFolder(paths, 10);

        assertThat(result.folderId()).isEqualTo(1320);
        assertThat(result.photoCount()).isEqualTo(7);
    }

    @Test
    void resolveCommonFolder_shouldFallbackToDominantLeaf_whenNoCommonPrefix() {
        Map<String, Integer> paths = new LinkedHashMap<>();
        paths.put("100/200", 2);
        paths.put("300/400", 5);

        MediaFolderResult result = MediaFolderResolver.resolveCommonFolder(paths, 7);

        assertThat(result.folderId()).isEqualTo(400);
        assertThat(result.photoCount()).isEqualTo(5);
    }

    @Test
    void resolveCommonFolder_shouldIgnoreInvalidPaths_andCountOnlyValid() {
        Map<String, Integer> paths = new LinkedHashMap<>();
        paths.put("165/1262/1263", 8);
        paths.put("wayline-xyz", 2);

        MediaFolderResult result = MediaFolderResolver.resolveCommonFolder(paths, 10);

        assertThat(result.folderId()).isEqualTo(1263);
        // 存在无法识别的照片时，不使用平台 total，只计可识别的照片
        assertThat(result.photoCount()).isEqualTo(8);
    }

    // ── resolveDominantLeaf ──

    @Test
    void resolveDominantLeaf_shouldReturnLeafWithMostPhotos() {
        Map<String, Integer> paths = new LinkedHashMap<>();
        paths.put("165/1274/1275", 8);
        paths.put("165/1274/1275/1276", 2);
        paths.put("165/1262/1263", 9);

        MediaFolderResult result = MediaFolderResolver.resolveDominantLeaf(paths);

        assertThat(result.folderId()).isEqualTo(1263);
        assertThat(result.photoCount()).isEqualTo(9);
    }

    @Test
    void resolveDominantLeaf_shouldMergeCountsOfSameLeaf() {
        // 旧格式 "1263" 与新格式 "165/1262/1263" 指向同一叶子目录，计数应合并
        Map<String, Integer> paths = new LinkedHashMap<>();
        paths.put("1263", 4);
        paths.put("165/1262/1263", 4);
        paths.put("165/1319/1320", 6);

        MediaFolderResult result = MediaFolderResolver.resolveDominantLeaf(paths);

        assertThat(result.folderId()).isEqualTo(1263);
        assertThat(result.photoCount()).isEqualTo(8);
    }

    @Test
    void resolveDominantLeaf_shouldReturnReason_whenNothingUsable() {
        assertThat(MediaFolderResolver.resolveDominantLeaf(Map.of()).unavailableReason())
                .isEqualTo(MediaFolderResolver.REASON_NO_PHOTO);
        assertThat(MediaFolderResolver.resolveDominantLeaf(Map.of("x/y", 1)).unavailableReason())
                .isEqualTo(MediaFolderResolver.REASON_PATH_UNRECOGNIZED);
    }

    // ── MediaFolderResult.moreInformative ──

    @Test
    void moreInformative_shouldPreferPathUnrecognizedOverNoPhoto() {
        MediaFolderResult noPhoto = MediaFolderResult.unavailable(MediaFolderResolver.REASON_NO_PHOTO, 0);
        MediaFolderResult unrecognized =
                MediaFolderResult.unavailable(MediaFolderResolver.REASON_PATH_UNRECOGNIZED, 5);

        assertThat(MediaFolderResult.moreInformative(noPhoto, unrecognized)).isSameAs(unrecognized);
        assertThat(MediaFolderResult.moreInformative(unrecognized, noPhoto)).isSameAs(unrecognized);
        assertThat(MediaFolderResult.moreInformative(noPhoto, noPhoto)).isSameAs(noPhoto);
    }

    @Test
    void parsePath_shouldReturnImmutableList() {
        List<Integer> segments = MediaFolderResolver.parsePath("165/1263");
        assertThat(segments).isUnmodifiable();
    }
}
