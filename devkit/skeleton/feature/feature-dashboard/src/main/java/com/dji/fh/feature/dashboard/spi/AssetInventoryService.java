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

package com.dji.fh.feature.dashboard.spi;

import java.util.List;

/**
 * 看板资产设备库查询，不与地图遥测使用的设备拓扑混用。
 *
 * @author DJI DevKit Team
 */
public interface AssetInventoryService {

    /**
     * 读取完整设备库快照，包含关联设备并按 SN 去重。
     *
     * @return 设备库快照；查询失败时抛出异常，不返回不完整列表
     */
    List<AssetDevice> listDevices();

    /**
     * 设备库资产统计所需的最小字段。
     *
     * @param sn 设备 SN
     * @param deviceClass 平台设备型号类别
     * @param online 平台设备库的在线状态
     */
    record AssetDevice(String sn, String deviceClass, boolean online) {
    }
}
