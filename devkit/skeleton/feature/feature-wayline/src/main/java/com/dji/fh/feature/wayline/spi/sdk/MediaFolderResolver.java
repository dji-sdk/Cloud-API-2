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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 媒体文件 {@code filePath} → 重建用文件夹 id 的解析器（纯函数，无 SDK 依赖）。
 *
 * <p>平台媒体文件的 {@code filePath} 是从根目录起的<b>文件夹 id 路径</b>，例如
 * {@code 165/1274/1275/1276}（165 为项目根目录，各段均为文件夹 id；旧数据为单段 {@code 265}）。
 * 同一次飞行的照片可能分布在任务目录及其子目录中（HYAPP-220269 实测：8 张在
 * {@code 165/1274/1275}、2 张在 {@code 165/1274/1275/1276}）。
 *
 * <p>两种解析策略：
 * <ul>
 *   <li>{@link #resolveCommonFolder}：取全部照片路径的最长公共前缀的末级目录，
 *       即「包含该次飞行全部照片的最小目录」。公共前缀只剩根目录（或为空）时，
 *       选根会把整个项目的照片拿去重建，此时退化为 {@link #resolveDominantLeaf}。
 *       适用于按 flight_id / 时间窗精确关联的照片集合。</li>
 *   <li>{@link #resolveDominantLeaf}：取照片最多的叶子目录。适用于按设备全量聚合的启发式回退，
 *       避免公共前缀过宽把其他航次照片纳入。</li>
 * </ul>
 *
 * @author DJI DevKit Team
 */
final class MediaFolderResolver {

    /** 不可用原因：该执行未关联到任何照片。 */
    static final String REASON_NO_PHOTO = "NO_PHOTO";

    /** 不可用原因：有照片，但其所在路径无法识别为文件夹 id。 */
    static final String REASON_PATH_UNRECOGNIZED = "PATH_UNRECOGNIZED";

    /** 不可用原因：媒体查询失败（SDK 报错或超时）。 */
    static final String REASON_QUERY_FAILED = "QUERY_FAILED";

    /** filePath 路径分隔符。 */
    private static final String PATH_SEPARATOR = "/";

    /** 单段文件夹 id：1~9 位数字，保证不溢出 int。 */
    private static final Pattern FOLDER_ID_SEGMENT = Pattern.compile("\\d{1,9}");

    /** 根目录深度：公共前缀不超过该深度时视为「只有根目录相同」。 */
    private static final int ROOT_DEPTH = 1;

    private MediaFolderResolver() {
    }

    /**
     * 把 {@code filePath} 解析为文件夹 id 段列表。
     *
     * <p>容忍首尾分隔符；任一段非数字、为空或超出 int 范围，整条路径视为无法识别。
     *
     * @param filePath 媒体文件 filePath（可能为 null）
     * @return 不可变的文件夹 id 列表（根 → 叶）；无法识别时返回空列表
     */
    static List<Integer> parsePath(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return List.of();
        }
        String trimmed = stripSeparators(filePath.trim());
        if (trimmed.isEmpty()) {
            return List.of();
        }
        String[] parts = trimmed.split(PATH_SEPARATOR, -1);
        List<Integer> segments = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (!FOLDER_ID_SEGMENT.matcher(part).matches()) {
                return List.of();
            }
            segments.add(Integer.valueOf(part));
        }
        return Collections.unmodifiableList(segments);
    }

    /**
     * 取全部照片路径的最长公共前缀末级目录（公共前缀只剩根目录时退化为照片最多的叶子目录）。
     *
     * <p>照片数：公共前缀覆盖全部可识别照片且不存在无法识别的照片时，取
     * {@code max(已扫描数, platformTotal)}，以兼容扫描达到上限未覆盖全部照片的情况；
     * 否则只计可识别且落在所选目录下的照片。
     *
     * @param pathCounts    filePath → 照片数
     * @param platformTotal 平台返回的照片总数（{@code GetMediaFilesListResults.total}）
     * @return 解析结果
     */
    static MediaFolderResult resolveCommonFolder(Map<String, Integer> pathCounts, int platformTotal) {
        int scanned = sum(pathCounts.values());
        if (scanned == 0) {
            return MediaFolderResult.unavailable(REASON_NO_PHOTO, 0);
        }
        Map<List<Integer>, Integer> valid = parseAll(pathCounts);
        if (valid.isEmpty()) {
            return MediaFolderResult.unavailable(REASON_PATH_UNRECOGNIZED, scanned);
        }

        List<Integer> prefix = longestCommonPrefix(valid.keySet());
        if (isTooBroad(prefix, valid.keySet())) {
            return dominantLeaf(valid);
        }
        int validCount = sum(valid.values());
        boolean allRecognized = validCount == scanned;
        int photoCount = allRecognized ? Math.max(validCount, platformTotal) : validCount;
        return MediaFolderResult.available(prefix.get(prefix.size() - 1), photoCount);
    }

    /**
     * 取照片最多的叶子目录（同一叶子目录的不同路径写法会合并计数）。
     *
     * @param pathCounts filePath → 照片数
     * @return 解析结果
     */
    static MediaFolderResult resolveDominantLeaf(Map<String, Integer> pathCounts) {
        int scanned = sum(pathCounts.values());
        if (scanned == 0) {
            return MediaFolderResult.unavailable(REASON_NO_PHOTO, 0);
        }
        Map<List<Integer>, Integer> valid = parseAll(pathCounts);
        if (valid.isEmpty()) {
            return MediaFolderResult.unavailable(REASON_PATH_UNRECOGNIZED, scanned);
        }
        return dominantLeaf(valid);
    }

    // ── 私有方法 ──

    private static MediaFolderResult dominantLeaf(Map<List<Integer>, Integer> valid) {
        Map<Integer, Integer> leafCounts = new LinkedHashMap<>();
        for (Map.Entry<List<Integer>, Integer> e : valid.entrySet()) {
            List<Integer> segments = e.getKey();
            leafCounts.merge(segments.get(segments.size() - 1), e.getValue(), Integer::sum);
        }
        Map.Entry<Integer, Integer> best = null;
        for (Map.Entry<Integer, Integer> e : leafCounts.entrySet()) {
            if (best == null || e.getValue() > best.getValue()) {
                best = e;
            }
        }
        return MediaFolderResult.available(best.getKey(), best.getValue());
    }

    private static Map<List<Integer>, Integer> parseAll(Map<String, Integer> pathCounts) {
        Map<List<Integer>, Integer> valid = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : pathCounts.entrySet()) {
            List<Integer> segments = parsePath(e.getKey());
            if (!segments.isEmpty()) {
                valid.merge(segments, e.getValue(), Integer::sum);
            }
        }
        return valid;
    }

    private static List<Integer> longestCommonPrefix(Iterable<List<Integer>> paths) {
        List<Integer> prefix = null;
        for (List<Integer> path : paths) {
            if (prefix == null) {
                prefix = path;
                continue;
            }
            int len = 0;
            int max = Math.min(prefix.size(), path.size());
            while (len < max && prefix.get(len).equals(path.get(len))) {
                len++;
            }
            prefix = prefix.subList(0, len);
        }
        return prefix == null ? List.of() : prefix;
    }

    /**
     * 公共前缀为空，或只剩根目录而存在更深的路径时，视为过宽（选它会纳入整个项目的照片）。
     */
    private static boolean isTooBroad(List<Integer> prefix, Iterable<List<Integer>> paths) {
        if (prefix.isEmpty()) {
            return true;
        }
        if (prefix.size() > ROOT_DEPTH) {
            return false;
        }
        for (List<Integer> path : paths) {
            if (path.size() > ROOT_DEPTH) {
                return true;
            }
        }
        return false;
    }

    private static String stripSeparators(String path) {
        int start = 0;
        int end = path.length();
        while (start < end && path.startsWith(PATH_SEPARATOR, start)) {
            start++;
        }
        while (end > start && path.startsWith(PATH_SEPARATOR, end - 1)) {
            end--;
        }
        return path.substring(start, end);
    }

    private static int sum(Iterable<Integer> values) {
        int total = 0;
        for (Integer v : values) {
            total += v;
        }
        return total;
    }
}
