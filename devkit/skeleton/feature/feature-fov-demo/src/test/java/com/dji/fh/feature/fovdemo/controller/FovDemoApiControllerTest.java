// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo.controller;

import com.dji.fh.feature.fovdemo.model.DeviceContext;
import com.dji.fh.feature.fovdemo.model.DeviceVo;
import com.dji.fh.feature.fovdemo.model.PayloadListData;
import com.dji.fh.feature.fovdemo.model.StreamUrlResponse;
import com.dji.fh.feature.fovdemo.service.ControlService;
import com.dji.fh.feature.fovdemo.service.DeviceService;
import com.dji.fh.feature.fovdemo.service.DeviceSessionService;
import com.dji.fh.feature.fovdemo.service.LiveService;
import com.dji.fh.feature.fovdemo.service.PayloadService;
import com.dji.fh.feature.fovdemo.service.SessionRegistry;
import com.dji.fh.feature.fovdemo.service.SessionService;
import com.dji.fh.kernel.spi.auth.RequireAuthenticated;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FovDemoApiControllerTest {

    private SessionService sessionService;
    private DeviceService deviceService;
    private DeviceSessionService deviceSessionService;
    private ControlService controlService;
    private LiveService liveService;
    private PayloadService payloadService;
    private SessionRegistry registry;
    private MockMvc mockMvc;
    private MockHttpSession session;

    @BeforeEach
    void setUp() {
        sessionService = mock(SessionService.class);
        deviceService = mock(DeviceService.class);
        deviceSessionService = mock(DeviceSessionService.class);
        controlService = mock(ControlService.class);
        liveService = mock(LiveService.class);
        payloadService = mock(PayloadService.class);
        registry = mock(SessionRegistry.class);
        FovDemoApiController controller = new FovDemoApiController(
                sessionService, deviceService, deviceSessionService,
                controlService, liveService, payloadService, registry);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new FovDemoExceptionHandler())
                .build();
        session = new MockHttpSession();
    }

    @Test
    void class_shouldRequireAuthentication() {
        assertThat(FovDemoApiController.class.isAnnotationPresent(RequireAuthenticated.class)).isTrue();
    }

    @Test
    void initSession_shouldMarkReady() throws Exception {
        mockMvc.perform(post("/api/fov-demo/v1/session/init").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        verify(sessionService).initSession(session.getId());
    }

    @Test
    void listDevices_shouldReturnDevices() throws Exception {
        when(sessionService.isReady(session.getId())).thenReturn(true);
        DeviceVo vo = new DeviceVo();
        vo.setGatewaySn("GW-1");
        when(deviceService.listDevices()).thenReturn(List.of(vo));

        mockMvc.perform(get("/api/fov-demo/v1/devices").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.devices[0].gatewaySn").value("GW-1"));
    }

    @Test
    void listDevices_shouldReturnConflict_whenSessionNotReady() throws Exception {
        when(sessionService.isReady(session.getId())).thenReturn(false);

        mockMvc.perform(get("/api/fov-demo/v1/devices").session(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));
    }

    @Test
    void selectDevice_shouldDelegate() throws Exception {
        when(sessionService.isReady(session.getId())).thenReturn(true);

        mockMvc.perform(post("/api/fov-demo/v1/devices/select")
                        .session(session)
                        .contentType("application/json")
                        .content("{\"gatewaySn\":\"GW-1\"}"))
                .andExpect(status().isOk());
        verify(deviceSessionService).select(session.getId(), "GW-1");
    }

    @Test
    void deselectDevice_shouldDelegate() throws Exception {
        mockMvc.perform(delete("/api/fov-demo/v1/devices/select").session(session))
                .andExpect(status().isOk());
        verify(deviceSessionService).deselect(session.getId());
    }

    @Test
    void listPayloads_shouldReturnPayloads() throws Exception {
        DeviceContext ctx = new DeviceContext();
        when(registry.getDeviceContext(session.getId())).thenReturn(ctx);
        PayloadListData data = new PayloadListData();
        when(payloadService.listPayloads(ctx)).thenReturn(data);

        mockMvc.perform(get("/api/fov-demo/v1/devices/payloads").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void listPayloads_shouldReturnConflict_whenNoDevice() throws Exception {
        when(registry.getDeviceContext(session.getId())).thenReturn(null);

        mockMvc.perform(get("/api/fov-demo/v1/devices/payloads").session(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));
    }

    @Test
    void confirmPayload_shouldDelegate() throws Exception {
        DeviceContext ctx = new DeviceContext();
        when(registry.getDeviceContext(session.getId())).thenReturn(ctx);
        PayloadListData data = new PayloadListData();
        when(payloadService.listPayloads(ctx)).thenReturn(data);

        mockMvc.perform(post("/api/fov-demo/v1/devices/payload")
                        .session(session)
                        .contentType("application/json")
                        .content("{\"payloadIndex\":\"81-0-0\"}"))
                .andExpect(status().isOk());
        verify(payloadService).confirmPayload(ctx, "81-0-0");
    }

    @Test
    void drcEndpoints_shouldDelegate() throws Exception {
        mockMvc.perform(post("/api/fov-demo/v1/control/drc-link").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/fov-demo/v1/control/drc-link").session(session))
                .andExpect(status().isOk());
        verify(controlService).connectDrc(session.getId());
        verify(controlService).disconnectDrc(session.getId());
    }

    @Test
    void stick_shouldDelegate() throws Exception {
        mockMvc.perform(post("/api/fov-demo/v1/control/stick")
                        .session(session)
                        .contentType("application/json")
                        .content("{\"roll\":1,\"pitch\":2,\"throttle\":3,\"yaw\":4,\"gimbalPitch\":5}"))
                .andExpect(status().isOk());
        verify(controlService).sendStick(anyString(), any());
    }

    @Test
    void gimbalReset_shouldDelegate() throws Exception {
        mockMvc.perform(post("/api/fov-demo/v1/control/gimbal-reset")
                        .session(session)
                        .contentType("application/json")
                        .content("{\"resetMode\":0}"))
                .andExpect(status().isOk());
        verify(controlService).resetGimbal(anyString(), any());
    }

    @Test
    void liveEndpoints_shouldDelegate() throws Exception {
        DeviceContext ctx = new DeviceContext();
        when(registry.getDeviceContext(session.getId())).thenReturn(ctx);
        when(sessionService.isReady(session.getId())).thenReturn(true);
        StreamUrlResponse response = new StreamUrlResponse("https://whep", "key", "81-0-0");
        when(liveService.getStreamUrl(ctx)).thenReturn(response);

        mockMvc.perform(get("/api/fov-demo/v1/live/stream-url").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.whepUrl").value("https://whep"));
        mockMvc.perform(post("/api/fov-demo/v1/live/start").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/fov-demo/v1/live/stop").session(session))
                .andExpect(status().isOk());
        verify(liveService).startLive(ctx);
        verify(liveService).stopLive(ctx);
    }
}
