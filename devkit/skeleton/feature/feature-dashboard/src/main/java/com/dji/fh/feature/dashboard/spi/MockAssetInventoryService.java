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

import com.dji.fh.kernel.spi.query.DeviceQueryService;
import com.dji.fh.kernel.spi.query.DeviceQueryService.DeviceSnapshot;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 非 SDK 模式的设备库替身，仅使用 Kernel mock 快照，不叠加设备事件状态。
 *
 * @author DJI DevKit Team
 */
public class MockAssetInventoryService implements AssetInventoryService {

    private final DeviceQueryService deviceQueryService;

    /**
     * 构造 mock 设备库。
     *
     * @param deviceQueryService Kernel mock 快照查询服务
     */
    public MockAssetInventoryService(DeviceQueryService deviceQueryService) {
        this.deviceQueryService = deviceQueryService;
    }

    /**
     * 递归展开快照，按 SN 保留首次出现的设备及其原始类别、在线状态。
     *
     * @return 去重后的设备库快照
     */
    @Override
    public List<AssetDevice> listDevices() {
        Map<String, AssetDevice> bySn = new LinkedHashMap<>();
        for (DeviceSnapshot snapshot : deviceQueryService.listDevices()) {
            collectDevice(snapshot, bySn);
        }
        return List.copyOf(bySn.values());
    }

    private static void collectDevice(DeviceSnapshot snapshot, Map<String, AssetDevice> bySn) {
        bySn.putIfAbsent(snapshot.sn(), new AssetDevice(snapshot.sn(), snapshot.deviceClass(), snapshot.online()));
        if (snapshot.subDevices() == null) {
            return;
        }
        for (DeviceSnapshot child : snapshot.subDevices()) {
            collectDevice(child, bySn);
        }
    }
}
