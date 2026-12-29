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

package com.dji.fh.feature.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.dji.fh.feature.dashboard.dto.DashboardStatsDto;
import com.dji.fh.feature.dashboard.dto.DockStatsDto;
import com.dji.fh.feature.dashboard.dto.ExecutionStatsDto;
import com.dji.fh.feature.dashboard.dto.FlightStatsDto;
import com.dji.fh.feature.dashboard.dto.TaskStatsDto;
import com.dji.fh.feature.dashboard.spi.AssetInventoryService;
import com.dji.fh.feature.dashboard.spi.AssetInventoryService.AssetDevice;
import com.dji.fh.feature.dashboard.spi.FlightTaskQueryService;
import com.dji.fh.feature.dashboard.spi.MediaCountService;
import com.dji.fh.feature.dashboard.spi.MockFlightTaskQueryService;
import com.dji.fh.feature.dashboard.spi.MockMediaCountService;
import com.dji.fh.feature.dashboard.spi.MockModelCountService;
import com.dji.fh.feature.dashboard.spi.MockPersonnelCountService;
import com.dji.fh.feature.dashboard.spi.MockWaylineQueryService;
import com.dji.fh.feature.dashboard.spi.ModelCountService;
import com.dji.fh.feature.dashboard.spi.PersonnelCountService;
import com.dji.fh.feature.dashboard.spi.WaylineQueryService;
import com.dji.fh.feature.device.DeviceProperties;
import com.dji.fh.feature.device.DeviceStatusService;
import com.dji.fh.kernel.spi.event.DeviceOfflineEvent;
import com.dji.fh.kernel.spi.event.DeviceOnlineEvent;
import com.dji.fh.kernel.spi.event.DeviceType;
import com.dji.fh.kernel.spi.event.OsdData;
import com.dji.fh.kernel.spi.event.OsdUpdateEvent;
import com.dji.fh.kernel.spi.query.DeviceQueryService.DeviceSnapshot;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class DashboardServiceTest {

    /** 固定时钟，保证存活超时兜底不会因真实时间流逝而误判离线。 */
    private static final Instant T0 = Instant.parse("2026-09-14T01:47:19Z");

    /** 与 setUp() 中注入的 DeviceStatusService 保持一致的存活超时。 */
    private static final Duration TEST_LIVENESS_TIMEOUT = Duration.ofMinutes(5);

    /** 测试用机场 SN（合成值，非真实设备）。 */
    private static final String DOCK_SN = "DOCK-SN-1";

    /** 测试用飞机 SN（合成值，非真实设备）。 */
    private static final String DRONE_SN = "DRONE-SN-1";

    private DashboardService dashboardService;
    private DeviceStatusService deviceStatusService;
    private FlightTaskQueryService taskQueryService;
    private WaylineQueryService waylineQueryService;
    private MediaCountService mediaCountService;
    private ModelCountService modelCountService;
    private PersonnelCountService personnelCountService;
    private AssetInventoryService assetInventoryService;
    private List<AssetDevice> stubInventory;

    /** SDK 查询结果替身：listAll() 以快照列表为骨架，事件只负责覆盖在线状态。 */
    private List<DeviceSnapshot> stubDevices;

    @BeforeEach
    void setUp() {
        stubDevices = new ArrayList<>();
        stubInventory = new ArrayList<>();
        assetInventoryService = () -> List.copyOf(stubInventory);
        deviceStatusService = new DeviceStatusService(
                new DeviceProperties(50, true, TEST_LIVENESS_TIMEOUT, null),
                () -> List.copyOf(stubDevices),
                Clock.fixed(T0, ZoneOffset.UTC));
        taskQueryService = new MockFlightTaskQueryService();
        waylineQueryService = new MockWaylineQueryService();
        mediaCountService = new MockMediaCountService();
        modelCountService = new MockModelCountService();
        personnelCountService = new MockPersonnelCountService();

        dashboardService = new DashboardService(
                deviceStatusService, taskQueryService, waylineQueryService,
                mediaCountService, modelCountService, personnelCountService, assetInventoryService);
    }

    @Test
    void getStats_shouldReturnNonNullDto() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        assertThat(stats).isNotNull();
        assertThat(stats.docks()).isNotNull();
        assertThat(stats.drones()).isNotNull();
        assertThat(stats.relays()).isNotNull();
        assertThat(stats.counts()).isNotNull();
        assertThat(stats.dataResults()).isNotNull();
        assertThat(stats.tasks()).isNotNull();
        assertThat(stats.execution()).isNotNull();
        assertThat(stats.flight()).isNotNull();
        assertThat(stats.devices()).isNotNull();
    }

    @Test
    void getStats_shouldReturnDeterministicResults() {
        DashboardStatsDto first = dashboardService.getStats("week");
        DashboardStatsDto second = dashboardService.getStats("week");
        assertThat(first.flight().count()).isEqualTo(second.flight().count());
        assertThat(first.tasks().daily()).isEqualTo(second.tasks().daily());
    }

    @Test
    void getStats_shouldReturnSevenDaysForWeekRange() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        assertThat(stats.tasks().daily()).hasSize(7);
        assertThat(stats.execution().daily()).hasSize(7);
        assertThat(stats.flight().daily()).hasSize(7);
    }

    @Test
    void getStats_shouldReturnThirtyDaysForMonthRange() {
        DashboardStatsDto stats = dashboardService.getStats("month");
        assertThat(stats.tasks().daily()).hasSize(30);
        assertThat(stats.execution().daily()).hasSize(30);
        assertThat(stats.flight().daily()).hasSize(30);
    }

    @Test
    void getStats_shouldReturnRealZeroRelays_whenNoRelayDevice() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        // 中继站来自设备库，不再是写死的 mock 数据
        assertThat(stats.relays().mock()).isFalse();
        assertThat(stats.relays().total()).isZero();
        assertThat(stats.relays().online()).isZero();
        assertThat(stats.relays().offline()).isZero();
    }

    @Test
    void getStats_shouldReturnPersonnelAsMockWhenZero() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        assertThat(stats.counts().personnel().mock()).isTrue();
        assertThat(stats.counts().personnel().value()).isZero();
    }

    @Test
    void getStats_shouldReturnWaylineCountFromService() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        assertThat(stats.counts().waylines()).isEqualTo(128);
    }

    @Test
    void getStats_shouldReturnMediaCountFromService() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        assertThat(stats.dataResults().media().total()).isEqualTo(128);
    }

    @Test
    void getStats_shouldReturnModelCountFromService() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        assertThat(stats.dataResults().models().total()).isEqualTo(24);
    }

    @Test
    void getStats_shouldReturnMockReportsWithFlag() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        assertThat(stats.dataResults().reports().mock()).isTrue();
    }

    @Test
    void getStats_shouldMarkDistanceAsRealWithinFlight() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        // 里程通过逐任务轨迹查询获取，不再标记为 mock
        assertThat(stats.flight().distanceKm().mock()).isFalse();
    }

    @Test
    void getStats_shouldReturnEmptyDeviceListWithoutEvents() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        assertThat(stats.devices()).isEmpty();
        assertThat(stats.docks().total()).isZero();
        assertThat(stats.drones().total()).isZero();
    }

    /**
     * 机场状态四字段语义固化测试。
     *
     * <p>现场现象是「机场已离线，看板仍显示 空闲 1（100.0%）、离线 0」。
     * 本组用例从看板出口锁定 {@code (total, idle, working, debugging, offline)} 的映射：
     * {@code working} / {@code debugging} 恒为 0（本服务不消费任务进度事件），
     * {@code idle} 等于在线机场数、{@code offline} 等于离线机场数，四项之和恒等于 {@code total}。
     */
    @Nested
    class DockStatsTests {

        /**
         * 注册一台 SDK 快照里 {@code online=true} 的机场 —— 模拟平台 device 表未回写离线的真实情形。
         */
        private void givenDockSnapshot(String sn, boolean snapshotOnline) {
            stubDevices.add(new DeviceSnapshot(sn, "DOCK", "D3", "机场", null, snapshotOnline));
        }

        /** 上线一台机场（快照同时登记，listAll 以快照列表为骨架）。 */
        private void givenOnlineDock(String sn) {
            givenDockSnapshot(sn, true);
            deviceStatusService.onDeviceOnline(
                    new DeviceOnlineEvent("test", sn, DeviceType.DOCK, "Dock3", "机场3"));
        }

        @Test
        void dockStats_shouldBeAllZero_whenNoDockAtAll() {
            DockStatsDto docks = dashboardService.getStats("week").docks();
            assertThat(docks.total()).isZero();
            assertThat(docks.idle()).isZero();
            assertThat(docks.working()).isZero();
            assertThat(docks.debugging()).isZero();
            assertThat(docks.offline()).isZero();
        }

        @Test
        void dockStats_shouldCountIdleAndNeverWorkingOrDebugging_whenDockOnline() {
            givenOnlineDock(DOCK_SN);
            stubInventory.add(new AssetDevice(DOCK_SN, "dock", true));

            DockStatsDto docks = dashboardService.getStats("week").docks();
            assertThat(docks.total()).isEqualTo(1);
            assertThat(docks.idle()).isEqualTo(1);
            // 未接入任务进度事件前，在线机场一律计入「空闲」，不得凭空产生作业/调试计数
            assertThat(docks.working()).isZero();
            assertThat(docks.debugging()).isZero();
            assertThat(docks.offline()).isZero();
        }

        @Test
        void dockStats_shouldKeepInventoryOnline_whenOfflineEventArrives() {
            givenOnlineDock(DOCK_SN);
            stubInventory.add(new AssetDevice(DOCK_SN, "dock", true));
            deviceStatusService.onDeviceOffline(
                    new DeviceOfflineEvent("test", DOCK_SN, DeviceType.DOCK, "关闭"));

            DashboardStatsDto stats = dashboardService.getStats("week");
            DockStatsDto docks = stats.docks();
            assertThat(docks.total()).isEqualTo(1);
            assertThat(docks.idle()).isEqualTo(1);
            assertThat(docks.working()).isZero();
            assertThat(docks.debugging()).isZero();
            assertThat(docks.offline()).isZero();
            assertThat(stats.devices()).isEmpty();
        }

        @Test
        void dockStats_shouldIgnoreOfflineEvent_whenInventoryHasNoDock() {
            // 拓扑中的下线事件不能向设备库统计补入资产。
            givenDockSnapshot(DOCK_SN, true);
            deviceStatusService.onDeviceOffline(
                    new DeviceOfflineEvent("test", DOCK_SN, DeviceType.DOCK, "心跳超时"));

            DashboardStatsDto stats = dashboardService.getStats("week");
            DockStatsDto docks = stats.docks();
            assertThat(docks.total()).isZero();
            assertThat(docks.idle()).isZero();
            assertThat(docks.offline()).isZero();
            assertThat(stats.devices()).isEmpty();
        }

        @Test
        void dockStats_shouldNotCountDrones() {
            stubInventory.add(new AssetDevice(DRONE_SN, "drone", true));
            stubDevices.add(new DeviceSnapshot(
                    DRONE_SN, "DRONE", "M4TD", "飞机", null, true));
            deviceStatusService.onDeviceOnline(new DeviceOnlineEvent(
                    "test", DRONE_SN, DeviceType.DRONE, "M4TD", "飞机"));

            DockStatsDto docks = dashboardService.getStats("week").docks();
            assertThat(docks.total()).isZero();
            assertThat(docks.idle()).isZero();
            assertThat(docks.offline()).isZero();
        }

        @Test
        void dockStats_shouldKeepSumEqualToTotal() {
            givenOnlineDock(DOCK_SN);
            givenOnlineDock("DOCK-SN-2");
            stubInventory.addAll(List.of(new AssetDevice(DOCK_SN, "dock", true),
                    new AssetDevice("DOCK-SN-2", "dock", false)));
            deviceStatusService.onDeviceOffline(
                    new DeviceOfflineEvent("test", "DOCK-SN-2", DeviceType.DOCK, "关闭"));

            DockStatsDto docks = dashboardService.getStats("week").docks();
            assertThat(docks.total()).isEqualTo(2);
            assertThat(docks.idle()).isEqualTo(1);
            assertThat(docks.offline()).isEqualTo(1);
            assertThat(docks.idle() + docks.working() + docks.debugging() + docks.offline())
                    .isEqualTo(docks.total());
        }
    }

    /**
     * 地图递归展开设备树，资产统计独立读取设备库。
     *
     * <p>现场现象：飞行器全部挂在遥控器 / 机场 / 基站的 childDevices 下，看板只遍历顶层，
     * 遥控器不能当成飞行器；树中的在线状态不能覆盖设备库统计。
     */
    @Nested
    class AssetTreeFlattenTests {

        private DeviceSnapshot snap(String sn, String cls, boolean online, DeviceSnapshot... children) {
            return new DeviceSnapshot(sn, cls, "M", "n-" + sn, null, online, List.of(children));
        }

        /** 登记一棵设备树：顶层节点及其子节点都进入快照列表（与 RealDeviceQueryService 的扁平化一致）。 */
        private void givenTree(DeviceSnapshot root) {
            stubDevices.add(root);
            stubDevices.addAll(root.subDevices());
        }

        @Test
        void drones_shouldCountDronesMountedUnderDock() {
            givenTree(snap("AP1", "airport", true, snap("DR1", "drone", true)));
            stubInventory.addAll(List.of(new AssetDevice("AP1", "airport", true),
                    new AssetDevice("DR1", "drone", true)));

            DashboardStatsDto stats = dashboardService.getStats("week");
            assertThat(stats.docks().total()).isEqualTo(1);
            assertThat(stats.drones().total()).isEqualTo(1);
            assertThat(stats.drones().online()).isEqualTo(1);
            assertThat(stats.devices()).extracting(m -> m.sn()).containsExactlyInAnyOrder("AP1", "DR1");
        }

        @Test
        void drones_shouldNotCountRemoteController_butCountItsDrone() {
            givenTree(snap("RC1", "rc", true, snap("DR1", "drone", false)));
            stubInventory.addAll(List.of(new AssetDevice("RC1", "rc", true),
                    new AssetDevice("DR1", "drone", false)));

            DashboardStatsDto stats = dashboardService.getStats("week");
            assertThat(stats.drones().total()).isEqualTo(1);
            assertThat(stats.drones().online()).isZero();
            assertThat(stats.drones().offline()).isEqualTo(1);
            assertThat(stats.docks().total()).isZero();
            assertThat(stats.devices()).isEmpty();
        }

        @Test
        void docks_shouldCountDockUnderBaseStation_notTheBaseStation() {
            givenTree(snap("BS1", "base_station", true,
                    snap("DR1", "drone", true), snap("DK1", "dock", true)));
            stubInventory.addAll(List.of(new AssetDevice("BS1", "base_station", true),
                    new AssetDevice("DR1", "drone", true), new AssetDevice("DK1", "dock", true)));

            DashboardStatsDto stats = dashboardService.getStats("week");
            assertThat(stats.docks().total()).isEqualTo(1);
            assertThat(stats.docks().idle()).isEqualTo(1);
            assertThat(stats.drones().total()).isEqualTo(1);
            assertThat(stats.devices()).extracting(m -> m.sn()).containsExactlyInAnyOrder("DR1", "DK1");
        }

        @Test
        void relays_shouldCountBaseStations_whichAreTheRelayStations() {
            givenTree(snap("BS1", "base_station", true,
                    snap("DR1", "drone", true), snap("DK1", "dock", true)));
            givenTree(snap("BS2", "base_station", false));
            stubInventory.addAll(List.of(new AssetDevice("BS1", "BASE_STATION", false),
                    new AssetDevice("BS2", "base_station", true)));

            DashboardStatsDto stats = dashboardService.getStats("week");
            // 基站（O4 地面站）本身就是中继站：2 个基站，1 在线 1 离线
            assertThat(stats.relays().total()).isEqualTo(2);
            assertThat(stats.relays().online()).isEqualTo(1);
            assertThat(stats.relays().offline()).isEqualTo(1);
            assertThat(stats.relays().mock()).isFalse();
        }

        @Test
        void relays_shouldAlsoCountRelayClassDevices_besideBaseStations() {
            givenTree(snap("BS1", "base_station", true,
                    snap("RL1", "relay", true), snap("RL2", "relay", false)));
            stubInventory.addAll(List.of(new AssetDevice("BS1", "base_station", true),
                    new AssetDevice("RL1", "ReLaY", true), new AssetDevice("RL2", "relay", false)));

            DashboardStatsDto stats = dashboardService.getStats("week");
            // 1 个基站 + 2 个 relay 类设备
            assertThat(stats.relays().total()).isEqualTo(3);
            assertThat(stats.relays().online()).isEqualTo(2);
            assertThat(stats.relays().offline()).isEqualTo(1);
        }

        @Test
        void relays_shouldNotCountRemoteControllersOrDocks() {
            givenTree(snap("RC1", "rc", true, snap("DR1", "drone", true)));
            givenTree(snap("AP1", "airport", true));
            stubInventory.addAll(List.of(new AssetDevice("RC1", "rc", true),
                    new AssetDevice("DR1", "drone", true), new AssetDevice("AP1", "airport", true)));

            assertThat(dashboardService.getStats("week").relays().total()).isZero();
        }

        @Test
        void markers_shouldDedupeBySn_whenAppearingUnderMultipleParents() {
            givenTree(snap("AP1", "airport", true, snap("DR1", "drone", true)));
            givenTree(snap("AP2", "airport", true, snap("DR1", "drone", true)));

            DashboardStatsDto stats = dashboardService.getStats("week");
            assertThat(stats.devices()).extracting(m -> m.sn()).containsExactlyInAnyOrder("AP1", "DR1", "AP2");
            assertThat(stats.drones().total()).isZero();
        }

        @Test
        void markers_shouldIncludeOnlineDronesAndDocks_excludeRemoteControllers() {
            givenTree(snap("AP1", "airport", true, snap("DR1", "drone", true)));
            givenTree(snap("RC1", "rc", true, snap("DR2", "drone", false)));

            List<String> markerSns = dashboardService.getStats("week").devices().stream()
                    .map(m -> m.sn()).toList();
            assertThat(markerSns).containsExactlyInAnyOrder("AP1", "DR1");
        }
    }

    @Test
    void getStats_shouldSeparateInventoryFromTopology_andPreserveOtherStats() {
        stubDevices.addAll(List.of(
                new DeviceSnapshot(DOCK_SN, "dock", "M", "机场", null, true),
                new DeviceSnapshot(DRONE_SN, "drone", "M", "飞机", null, true),
                new DeviceSnapshot("TOPOLOGY-ONLY", "drone", "M", "飞机", null, true)));
        deviceStatusService.onDeviceOnline(
                new DeviceOnlineEvent("test", DOCK_SN, DeviceType.DOCK, "M", "机场"));
        deviceStatusService.onDeviceOnline(
                new DeviceOnlineEvent("test", DRONE_SN, DeviceType.DRONE, "M", "飞机"));
        deviceStatusService.onOsdUpdate(new OsdUpdateEvent("test", DRONE_SN,
                new OsdData(Map.of("lat", 22.5, "lng", 113.9))));
        DashboardStatsDto baseline = dashboardService.getStats("week");
        stubInventory.addAll(List.of(
                new AssetDevice("INVENTORY-DOCK", "AiRpOrT", false),
                new AssetDevice("INVENTORY-DRONE", "DRONE", false),
                new AssetDevice("INVENTORY-RELAY", "ReLaY", false),
                new AssetDevice(DOCK_SN, "DoCk", false),
                new AssetDevice(DRONE_SN, "drone", false)));

        DashboardStatsDto stats = dashboardService.getStats("week");

        assertThat(stats.docks()).isEqualTo(new DockStatsDto(2, 0, 0, 0, 2));
        assertThat(stats.drones().total()).isEqualTo(2);
        assertThat(stats.drones().online()).isZero();
        assertThat(stats.drones().offline()).isEqualTo(2);
        assertThat(stats.relays().total()).isEqualTo(1);
        assertThat(stats.relays().online()).isZero();
        assertThat(stats.relays().offline()).isEqualTo(1);
        assertThat(stats.devices()).extracting(m -> m.sn())
                .containsExactlyInAnyOrder(DOCK_SN, DRONE_SN, "TOPOLOGY-ONLY");
        assertThat(stats.devices()).filteredOn(m -> m.sn().equals(DRONE_SN)).singleElement()
                .satisfies(marker -> {
                    assertThat(marker.lat()).isEqualTo(22.5);
                    assertThat(marker.lng()).isEqualTo(113.9);
                    assertThat(marker.status()).isEqualTo("online");
                });
        assertThat(stats.counts()).isEqualTo(baseline.counts());
        assertThat(stats.dataResults()).isEqualTo(baseline.dataResults());
        assertThat(stats.tasks()).isEqualTo(baseline.tasks());
        assertThat(stats.execution()).isEqualTo(baseline.execution());
        assertThat(stats.flight()).isEqualTo(baseline.flight());
    }

    @Test
    void getStats_shouldNotDefaultUnknownInventoryClassesToDrone_andDedupeBySn() {
        stubInventory.addAll(List.of(
                new AssetDevice("NULL", null, true), new AssetDevice("BLANK", " ", true),
                new AssetDevice("UNKNOWN", "unknown", true), new AssetDevice("RC", "rc", true),
                new AssetDevice(DRONE_SN, "DrOnE", false), new AssetDevice(DRONE_SN, "drone", true)));

        DashboardStatsDto stats = dashboardService.getStats("week");

        assertThat(stats.drones().total()).isEqualTo(1);
        assertThat(stats.drones().offline()).isEqualTo(1);
        assertThat(stats.drones().online()).isZero();
        assertThat(stats.docks().total()).isZero();
        assertThat(stats.relays().total()).isZero();
        assertThat(stats.devices()).isEmpty();
    }

    @Test
    void markers_shouldKeepDeviceTypeFallback_whenInventoryClassIsMissing() {
        stubDevices.add(new DeviceSnapshot(DRONE_SN, null, "M", "飞机", null, true));
        stubInventory.add(new AssetDevice(DRONE_SN, null, true));

        DashboardStatsDto stats = dashboardService.getStats("week");

        assertThat(stats.drones().total()).isZero();
        assertThat(stats.devices()).singleElement().satisfies(marker -> {
            assertThat(marker.sn()).isEqualTo(DRONE_SN);
            assertThat(marker.type()).isEqualTo("drone");
        });
    }

    @Test
    void getStats_shouldKeepInventoryOnline_whenTopologyLivenessExpires() {
        Clock clock = mock(Clock.class);
        when(clock.instant()).thenReturn(T0);
        stubDevices.add(new DeviceSnapshot(DOCK_SN, "dock", "M", "机场", null, true));
        stubInventory.add(new AssetDevice(DOCK_SN, "dock", true));
        DeviceStatusService topology = new DeviceStatusService(
                new DeviceProperties(50, true, TEST_LIVENESS_TIMEOUT, null),
                () -> List.copyOf(stubDevices), clock);
        topology.onDeviceOnline(new DeviceOnlineEvent("test", DOCK_SN, DeviceType.DOCK, "M", "机场"));
        when(clock.instant()).thenReturn(T0.plus(TEST_LIVENESS_TIMEOUT).plusSeconds(1));
        DashboardService service = new DashboardService(topology, taskQueryService, waylineQueryService,
                mediaCountService, modelCountService, personnelCountService, assetInventoryService);

        DashboardStatsDto stats = service.getStats("week");

        assertThat(stats.docks()).isEqualTo(new DockStatsDto(1, 1, 0, 0, 0));
        assertThat(stats.devices()).isEmpty();
    }

    @Test
    void getStats_shouldSurfaceInventoryFailure_insteadOfReturningZeroStats() {
        IllegalStateException failure = new IllegalStateException("Inventory unavailable");
        DashboardService service = new DashboardService(deviceStatusService, taskQueryService,
                waylineQueryService, mediaCountService, modelCountService, personnelCountService,
                () -> { throw failure; });

        assertThatThrownBy(() -> service.getStats("week")).isSameAs(failure);
    }

    @Test
    void tasks_shouldAggregateByType() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        TaskStatsDto tasks = stats.tasks();
        for (TaskStatsDto.DailyEntry entry : tasks.daily()) {
            assertThat(entry.planned()).isGreaterThanOrEqualTo(0);
            assertThat(entry.manual()).isGreaterThanOrEqualTo(0);
            assertThat(entry.planned() + entry.manual()).isGreaterThan(0);
        }
    }

    @Test
    void execution_shouldAggregateByStatus() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        ExecutionStatsDto execution = stats.execution();
        for (ExecutionStatsDto.DailyEntry entry : execution.daily()) {
            assertThat(entry.success()).isGreaterThanOrEqualTo(0);
            assertThat(entry.suspended()).isGreaterThanOrEqualTo(0);
            assertThat(entry.failed()).isGreaterThanOrEqualTo(0);
        }
    }

    @Test
    void flight_shouldHaveRealCountAndDurationWithMockedDistance() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        FlightStatsDto flight = stats.flight();
        assertThat(flight.count()).isGreaterThan(0);
        assertThat(flight.durationMinutes()).isGreaterThan(0);
        // 里程不再标记为 mock，值来自模拟任务的距离累加，应大于 0
        assertThat(flight.distanceKm().mock()).isFalse();
        assertThat(flight.distanceKm().value()).isGreaterThan(0);
    }

    @Test
    void flight_dailyMinutes_shouldSumToTotalDuration() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        FlightStatsDto flight = stats.flight();
        double dailySum = flight.daily().stream()
                .mapToDouble(FlightStatsDto.DailyEntry::minutes)
                .sum();
        // 时长按秒累加后统一换算，日明细与总计的偏差应仅来自各自的 2 位小数舍入
        assertThat(flight.durationMinutes()).isCloseTo(dailySum, within(0.5));
    }

    @Test
    void dailyDates_shouldBeInChronologicalOrder() {
        DashboardStatsDto stats = dashboardService.getStats("week");
        List<String> dates = stats.tasks().daily().stream()
                .map(TaskStatsDto.DailyEntry::date)
                .toList();
        for (int i = 1; i < dates.size(); i++) {
            assertThat(LocalDate.parse(dates.get(i)))
                    .isAfter(LocalDate.parse(dates.get(i - 1)));
        }
    }

    @Test
    void getStats_shouldGracefullyHandleTaskQueryFailure() {
        FlightTaskQueryService failingService = range -> {
            throw new RuntimeException("SDK unavailable");
        };
        DashboardService serviceWithFailure = new DashboardService(
                deviceStatusService, failingService, waylineQueryService,
                mediaCountService, modelCountService, personnelCountService, assetInventoryService);

        DashboardStatsDto stats = serviceWithFailure.getStats("week");

        assertThat(stats.tasks().daily()).hasSize(7);
        assertThat(stats.tasks().daily()).allMatch(
                e -> e.planned() == 0 && e.manual() == 0);
        assertThat(stats.flight().count()).isZero();
        assertThat(stats.flight().durationMinutes()).isZero();
        assertThat(stats.flight().distanceKm().mock()).isFalse();
    }

    @Test
    void getStats_shouldGracefullyHandleWaylineQueryFailure() {
        WaylineQueryService failingService = () -> {
            throw new RuntimeException("SDK unavailable");
        };
        DashboardService serviceWithFailure = new DashboardService(
                deviceStatusService, taskQueryService, failingService,
                mediaCountService, modelCountService, personnelCountService, assetInventoryService);

        DashboardStatsDto stats = serviceWithFailure.getStats("week");
        assertThat(stats.counts().waylines()).isZero();
    }

    @Test
    void getStats_shouldGracefullyHandleMediaCountFailure() {
        MediaCountService failingService = () -> {
            throw new RuntimeException("SDK unavailable");
        };
        DashboardService serviceWithFailure = new DashboardService(
                deviceStatusService, taskQueryService, waylineQueryService,
                failingService, modelCountService, personnelCountService, assetInventoryService);

        DashboardStatsDto stats = serviceWithFailure.getStats("week");
        assertThat(stats.dataResults().media().total()).isZero();
    }

    @Test
    void getStats_shouldGracefullyHandleModelCountFailure() {
        ModelCountService failingService = () -> {
            throw new RuntimeException("SDK unavailable");
        };
        DashboardService serviceWithFailure = new DashboardService(
                deviceStatusService, taskQueryService, waylineQueryService,
                mediaCountService, failingService, personnelCountService, assetInventoryService);

        DashboardStatsDto stats = serviceWithFailure.getStats("week");
        assertThat(stats.dataResults().models().total()).isZero();
    }
}
