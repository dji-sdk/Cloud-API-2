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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dji.fh.feature.dashboard.spi.AssetInventoryService.AssetDevice;
import com.dji.fh.kernel.spi.query.DeviceQueryService.DeviceSnapshot;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * mock 设备库快照展开与数据隔离测试。
 *
 * @author DJI DevKit Team
 */
class MockAssetInventoryServiceTest {

    @Test
    void listDevices_shouldFlattenAndDedupe_whenSnapshotsContainNestedAndFlatDevices() {
        DeviceSnapshot drone = new DeviceSnapshot("DR1", "DRONE", "M", "飞机", null, false);
        DeviceSnapshot dock = new DeviceSnapshot("DK1", "dock", "M", "机场", null, true, List.of(drone));
        DeviceSnapshot base = new DeviceSnapshot("BS1", "base_station", "M", "基站", null, true, List.of(dock));
        DeviceSnapshot duplicate = new DeviceSnapshot("DR1", "drone", "M", "飞机", null, true);
        MockAssetInventoryService service = new MockAssetInventoryService(
                () -> List.of(base, dock, drone, duplicate));

        assertThat(service.listDevices()).containsExactly(
                new AssetDevice("BS1", "base_station", true),
                new AssetDevice("DK1", "dock", true),
                new AssetDevice("DR1", "DRONE", false));
    }

    @Test
    void listDevices_shouldPreserveRawClassAndStatus_whenClassOrChildrenMissing() {
        MockAssetInventoryService service = new MockAssetInventoryService(() -> List.of(
                new DeviceSnapshot("UNKNOWN", null, null, null, null, false, null),
                new DeviceSnapshot("RC", "rc", null, null, null, true),
                new DeviceSnapshot("BLANK", " ", null, null, null, true)));

        assertThat(service.listDevices()).containsExactly(
                new AssetDevice("UNKNOWN", null, false),
                new AssetDevice("RC", "rc", true),
                new AssetDevice("BLANK", " ", true));
    }

    @Test
    void listDevices_shouldReadFreshSnapshots_whenSourceChanges() {
        List<DeviceSnapshot> snapshots = new ArrayList<>();
        MockAssetInventoryService service = new MockAssetInventoryService(() -> List.copyOf(snapshots));
        List<AssetDevice> before = service.listDevices();
        snapshots.add(new DeviceSnapshot("DK1", "dock", null, null, null, false));

        assertThat(before).isEmpty();
        assertThat(service.listDevices()).containsExactly(new AssetDevice("DK1", "dock", false));
    }

    @Test
    void listDevices_shouldPropagateFailure_whenSnapshotQueryFails() {
        IllegalStateException failure = new IllegalStateException("Mock snapshot unavailable");
        MockAssetInventoryService service = new MockAssetInventoryService(() -> { throw failure; });

        assertThatThrownBy(service::listDevices).isSameAs(failure);
    }
}
