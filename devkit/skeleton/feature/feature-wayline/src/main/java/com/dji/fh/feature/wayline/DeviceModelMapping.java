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

package com.dji.fh.feature.wayline;

import java.util.HashMap;
import java.util.Map;

/**
 * 设备型号三段码 → 可读名称映射。
 *
 * <p>SDK/平台返回的机型、负载型号均为 {@code {domain}-{type}-{subType}} 三段码
 * （如 {@code 0-67-1}、{@code 1-53-2}），直接展示给用户不可读（HYAPP-203097）。本类提供
 * 静态清单将三段码映射为可读的型号名称，与 {@link WaylineTypeMapping} 一致，由后端在
 * 组装 DTO 时完成映射，前端只做展示。
 *
 * <p>清单为静态维护，数据来源为平台自身的型号枚举（机型 {@code device_model_key_map}、
 * 负载 domain=1 相机枚举）。查找按三级兜底执行：
 * <ol>
 *   <li>三段码精确命中 {@link #MODEL_NAMES}；</li>
 *   <li>按 {@code {domain}-{type}} 型号族命中 {@link #FAMILY_NAMES}——平台负载清单只给出
 *       {@code subType=0}，而实环境会下发 {@code 1-53-2} 这类变体码，必须按族兜底；</li>
 *   <li>均未收录则<b>原样透传</b>，不退化为"未知"，保证最坏情况与改造前行为一致。</li>
 * </ol>
 *
 * @author DJI DevKit Team
 */
public final class DeviceModelMapping {

    /** 三段码分隔符。 */
    private static final String SEGMENT_SEPARATOR = "-";

    /** 型号族键的段数：{@code {domain}-{type}}。 */
    private static final int FAMILY_SEGMENT_COUNT = 2;

    /** 机型（含机场、遥控器）三段码 → 可读名称静态清单。 */
    private static final Map<String, String> MODEL_NAMES = Map.ofEntries(
            Map.entry("0-67-0", "pm320"),
            Map.entry("0-67-1", "pm320"),
            Map.entry("3-1-0", "ea210"),
            Map.entry("3-2-0", "ea220d"),
            Map.entry("3-3-0", "ea230d"),
            Map.entry("0-91-0", "ea220e"),
            Map.entry("0-91-1", "ea220t"),
            Map.entry("0-100-0", "ea230e"),
            Map.entry("0-100-1", "ea230t"),
            Map.entry("3-4-0", "ei200"),
            Map.entry("6-600-0", "ea600"),
            Map.entry("0-99-0", "wa345e"),
            Map.entry("0-99-1", "wa345t"),
            Map.entry("2-174-0", "rc701"),
            Map.entry("0-103-0", "pm440"),
            Map.entry("0-77-3", "WM265EA"),
            Map.entry("6-610-0", "ea610relay"),
            Map.entry("3-5-0", "ea610"),
            Map.entry("8-135-0", "ea610"),
            Map.entry("0-130-0", "ea340t"),
            Map.entry("9-131-0", "ea340d"),
            Map.entry("0-139-0", "pm355"),
            Map.entry("2-197-0", "rc710")
    );

    /**
     * 负载型号族 {@code {domain}-{type}} → 可读名称静态清单。
     *
     * <p>负载 domain 固定为 1，subType 为镜头/变体位（实环境出现 {@code 1-53-2}、
     * {@code 1-99-2}、{@code 1-122-2}），同一 type 共用名称，故按族维护。
     */
    private static final Map<String, String> PAYLOAD_FAMILY_NAMES = Map.ofEntries(
            Map.entry("1-20", "Z30"),
            Map.entry("1-26", "XT2"),
            Map.entry("1-39", "FPV"),
            Map.entry("1-41", "XTS"),
            Map.entry("1-42", "H20"),
            Map.entry("1-43", "H20T"),
            Map.entry("1-50", "EP600"),
            Map.entry("1-52", "M30D"),
            Map.entry("1-53", "M30T"),
            Map.entry("1-61", "H20N"),
            Map.entry("1-66", "M3E"),
            Map.entry("1-67", "M3T"),
            Map.entry("1-80", "M10E"),
            Map.entry("1-81", "M10T"),
            Map.entry("1-82", "EP300E"),
            Map.entry("1-83", "EP300T"),
            Map.entry("1-84", "EP810"),
            Map.entry("1-88", "M4E"),
            Map.entry("1-89", "M4T"),
            Map.entry("1-98", "M4D"),
            Map.entry("1-99", "M4TD"),
            Map.entry("1-117", "EP820"),
            Map.entry("1-121", "EA340E"),
            Map.entry("1-122", "EA340T"),
            Map.entry("1-128", "PM355T"),
            Map.entry("1-129", "M3TA"),
            Map.entry("1-176", "Assistant"),
            Map.entry("1-90742", "EP800")
    );

    /** 型号族兜底清单：负载族 + 由 {@link #MODEL_NAMES} 推导出的无歧义机型族。 */
    private static final Map<String, String> FAMILY_NAMES = buildFamilyNames();

    private DeviceModelMapping() {
    }

    /**
     * 将设备型号三段码转为可读名称。
     *
     * @param modelKey 设备型号三段码（可能为 null 或空白）
     * @return 可读名称；null / 空白返回空串；未收录编码原样返回
     */
    public static String nameOf(String modelKey) {
        if (modelKey == null || modelKey.isBlank()) {
            return "";
        }
        String exactName = MODEL_NAMES.get(modelKey);
        if (exactName != null) {
            return exactName;
        }
        String familyKey = familyKeyOf(modelKey);
        if (familyKey == null) {
            return modelKey;
        }
        return FAMILY_NAMES.getOrDefault(familyKey, modelKey);
    }

    /**
     * 构建型号族兜底清单。
     *
     * <p>机型族由 {@link #MODEL_NAMES} 推导：同一 {@code {domain}-{type}} 下所有 subType
     * 名称一致时才收录（如 {@code 0-67-*} 均为 pm320）；名称不一致的族（如
     * {@code 0-91-0}=ea220e 与 {@code 0-91-1}=ea220t）存在歧义，不做兜底，保持原样透传。
     *
     * @return 不可变的型号族 → 名称映射
     */
    private static Map<String, String> buildFamilyNames() {
        Map<String, String> families = new HashMap<>();
        Map<String, Boolean> ambiguous = new HashMap<>();
        for (Map.Entry<String, String> entry : MODEL_NAMES.entrySet()) {
            String familyKey = familyKeyOf(entry.getKey());
            if (familyKey == null) {
                continue;
            }
            String existing = families.putIfAbsent(familyKey, entry.getValue());
            if (existing != null && !existing.equals(entry.getValue())) {
                ambiguous.put(familyKey, Boolean.TRUE);
            }
        }
        ambiguous.keySet().forEach(families::remove);
        families.putAll(PAYLOAD_FAMILY_NAMES);
        return Map.copyOf(families);
    }

    /**
     * 提取型号族键 {@code {domain}-{type}}。
     *
     * @param modelKey 设备型号三段码
     * @return 型号族键；段数不足 2 段时返回 null
     */
    private static String familyKeyOf(String modelKey) {
        int firstSeparator = modelKey.indexOf(SEGMENT_SEPARATOR);
        if (firstSeparator < 0) {
            return null;
        }
        int secondSeparator = modelKey.indexOf(SEGMENT_SEPARATOR, firstSeparator + 1);
        if (secondSeparator < 0) {
            return null;
        }
        String[] segments = modelKey.split(SEGMENT_SEPARATOR, FAMILY_SEGMENT_COUNT + 1);
        return segments[0] + SEGMENT_SEPARATOR + segments[1];
    }
}
