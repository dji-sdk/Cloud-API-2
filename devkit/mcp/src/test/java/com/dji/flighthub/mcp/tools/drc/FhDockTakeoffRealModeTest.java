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

package com.dji.flighthub.mcp.tools.drc;

import com.dji.flighthub.mcp.config.FlightHubProperties;
import com.dji.flighthub.mcp.sdk.SdkService;
import com.dji.flighthub.mcp.session.FlightPhase;
import com.dji.flighthub.mcp.session.SessionContext;
import com.dji.flighthub.mcp.session.SessionManager;
import com.dji.flighthubsdk.FlightHubCallback;
import com.dji.flighthubsdk.bean.DockLocation;
import com.dji.flighthubsdk.bean.FlightHubError;
import com.dji.flighthubsdk.bean.TakeoffResult;
import com.dji.flighthubsdk.core.ControlAuthModule;
import com.dji.flighthubsdk.core.Dock;
import com.dji.flighthubsdk.core.DockOsdModule;
import com.dji.flighthubsdk.core.Drone;
import com.dji.flighthubsdk.core.FlightControlModule;
import com.dji.flighthubsdk.core.TakeoffModule;
import com.dji.flighthubsdk.generated.FlightHubSdkErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 真实 SDK 分支（FH_MOCK=false）下机场托管工具的模拟验证。
 *
 * <p>用 Mockito 替身模拟 SDK 的 Drone/Dock/回调，断言机场托管起飞与返航：
 * <ol>
 *   <li>不调用 acquireFlightControlAuthority（即不下发 flight_authority_grab，避免 212018 超时）</li>
 *   <li>不建立 DRC 链路</li>
 *   <li>真实 SDK 指令（takeoff / returnHome）被调用且返回成功</li>
 * </ol>
 *
 * <p>覆盖 HYAPP-226000 的修复行为；mock 模式本身不抢控，无法作为修复证据。
 *
 * @author DJI FlightHub SDK Team
 */
class FhDockTakeoffRealModeTest {

    private static final String DRONE_SN = "DRONE-REAL-001";

    private static final String DOCK_SN = "DOCK-REAL-001";

    private static final double DOCK_LATITUDE = 22.55;

    private static final double DOCK_LONGITUDE = 113.95;

    private static final String FLIGHT_ID = "FLIGHT-REAL-001";

    private FlightHubProperties properties;

    private SessionManager sessionManager;

    private Drone drone;

    private ControlAuthModule controlAuthModule;

    private TakeoffModule takeoffModule;

    private FlightControlModule flightControlModule;

    private Dock dock;

    @BeforeEach
    void setUp() {
        properties = new FlightHubProperties();
        properties.getSecurity().setMaxLevel(3);
        sessionManager = new SessionManager(properties);

        drone = mock(Drone.class);
        controlAuthModule = mock(ControlAuthModule.class);
        takeoffModule = mock(TakeoffModule.class);
        flightControlModule = mock(FlightControlModule.class);
        when(drone.getControlAuthModule()).thenReturn(controlAuthModule);
        when(drone.getTakeoffModule()).thenReturn(takeoffModule);
        when(drone.getFlightControlModule()).thenReturn(flightControlModule);

        dock = mock(Dock.class);
        DockOsdModule dockOsdModule = mock(DockOsdModule.class);
        when(dock.getDockOsdModule()).thenReturn(dockOsdModule);
        when(dockOsdModule.listenDockLocation(any())).thenAnswer(invocation -> {
            FlightHubCallback.DockLocationCallback callback = invocation.getArgument(0);
            callback.onResult(dockLocation());
            return 0;
        });

        doAnswer(invocation -> {
            FlightHubCallback.TakeoffCallback callback = invocation.getArgument(1);
            TakeoffResult result = new TakeoffResult();
            result.setFlightId(FLIGHT_ID);
            callback.onResult(success(), result);
            return null;
        }).when(takeoffModule).takeoff(any(), any());

        doAnswer(invocation -> {
            FlightHubCallback.ResultCallbackWithError callback = invocation.getArgument(0);
            callback.onResult(success());
            return null;
        }).when(flightControlModule).returnHome(any());
    }

    @Test
    void takeoff_shouldSkipControlAuthorityAndCallTakeoff_whenRealSdkMode() {
        FhTakeoffTool tool = new FhTakeoffTool(sessionManager, realModeSdkService(), properties);
        SessionContext session = sessionManager.createSession("uuid", "ws");

        Map<String, Object> result = tool.execute(Map.of(
                "drone_sn", DRONE_SN,
                "dock_sn", DOCK_SN,
                "target_height", 50.0,
                "confirm", true
        ));

        assertEquals(true, result.get("success"), "机场托管起飞应成功: " + result);
        verify(takeoffModule, times(1)).takeoff(any(), any());
        verify(controlAuthModule, never()).acquireFlightControlAuthority(any());
        assertFalse(session.hasControlOf(DRONE_SN), "机场托管起飞不应抢占飞行控制权");
        assertFalse(session.hasDrcLinkTo(DRONE_SN), "机场托管起飞不应建立 DRC 链路");
        assertEquals(FlightPhase.TAKING_OFF, session.getFlightPhase());
        assertEquals(FLIGHT_ID, session.getActiveFlightId());
    }

    @Test
    void returnHome_shouldSkipControlAuthorityAndCallReturnHome_whenRealSdkMode() {
        FhReturnHomeTool tool = new FhReturnHomeTool(sessionManager, realModeSdkService());
        SessionContext session = sessionManager.createSession("uuid", "ws");

        Map<String, Object> result = tool.execute(Map.of(
                "drone_sn", DRONE_SN,
                "action", "start",
                "confirm", true
        ));

        assertEquals(true, result.get("success"), "机场托管返航应成功: " + result);
        verify(flightControlModule, times(1)).returnHome(any());
        verify(controlAuthModule, never()).acquireFlightControlAuthority(any());
        assertFalse(session.hasControlOf(DRONE_SN), "机场托管返航不应抢占飞行控制权");
        assertEquals(FlightPhase.RETURNING, session.getFlightPhase());
    }

    private SdkService realModeSdkService() {
        return new SdkService() {
            @Override
            public boolean isMockMode() {
                return false;
            }

            @Override
            public Drone getDrone(String sn) {
                return DRONE_SN.equals(sn) ? drone : null;
            }

            @Override
            public Dock getDock(String sn) {
                return DOCK_SN.equals(sn) ? dock : null;
            }
        };
    }

    private static DockLocation dockLocation() {
        DockLocation location = new DockLocation();
        location.setLatitude(DOCK_LATITUDE);
        location.setLongitude(DOCK_LONGITUDE);
        location.setHeight(10.0);
        location.setHeading(0.0);
        return location;
    }

    private static FlightHubError success() {
        return new FlightHubError(FlightHubSdkErrorCode.SUCCESS);
    }
}
