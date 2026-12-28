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

import java.util.Map;

/**
 * 航线类型整数编码 → 中文标签映射。
 *
 * <p>编码取自 SDK 航线列表接口 {@code WaylineListItemResult.waylineTypes} 的后端枚举
 * （见 SDK {@code WaylineDetailKmzData.waylineType} 文档，HYAPP-180929）：
 * <ul>
 *   <li>0  → 航点航线（WAYPOINT）</li>
 *   <li>1  → 面状航线，正射（MAPPING2D）</li>
 *   <li>2  → 面状航线，倾斜（MAPPING3D）</li>
 *   <li>3  → 带状航线（MAPPINGSTRIP）</li>
 *   <li>4  → 斜面航线（MAPPING2D_Facade）</li>
 *   <li>5  → 几何体航线（SOLID）</li>
 *   <li>7  → 贴近摄影航线（MAPPING）</li>
 *   <li>8  → AI 巡逻航线（AI_PATROL）</li>
 * </ul>
 * 注意：前端航线编辑器 {@code enabledWaylineTypes} 使用另一套编码（3=Solid、4=MappingStripe），
 * 不能用于本映射。1、2 在前端展示上合并为"面状航线"。未知编码统一返回"未知类型"。
 *
 * @author DJI DevKit Team
 */
public final class WaylineTypeMapping {

    /** 未知类型的兜底标签 */
    public static final String UNKNOWN_LABEL = "未知类型";

    private static final Map<Integer, String> WAYLINE_TYPE_LABELS = Map.ofEntries(
            Map.entry(0, "航点航线"),
            Map.entry(1, "面状航线"),
            Map.entry(2, "面状航线"),
            Map.entry(3, "带状航线"),
            Map.entry(4, "斜面航线"),
            Map.entry(5, "几何体航线"),
            Map.entry(7, "贴近摄影航线"),
            Map.entry(8, "AI 巡逻航线")
    );

    private WaylineTypeMapping() {
    }

    /**
     * 将航线类型编码转为中文标签。
     *
     * @param type 航线类型编码（可能为 null）
     * @return 中文标签，null 或未知编码返回 {@link #UNKNOWN_LABEL}
     */
    public static String labelOf(Integer type) {
        if (type == null) {
            return UNKNOWN_LABEL;
        }
        return WAYLINE_TYPE_LABELS.getOrDefault(type, UNKNOWN_LABEL);
    }
}
