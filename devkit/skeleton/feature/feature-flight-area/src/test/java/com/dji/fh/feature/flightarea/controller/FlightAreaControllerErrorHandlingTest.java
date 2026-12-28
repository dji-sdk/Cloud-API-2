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

package com.dji.fh.feature.flightarea.controller;

import com.dji.fh.feature.flightarea.model.CreateFlightAreaRequest;
import com.dji.fh.feature.flightarea.model.FlightAreaItem;
import com.dji.fh.feature.flightarea.model.FlightAreaListRequest;
import com.dji.fh.feature.flightarea.model.UpdateFlightAreaRequest;
import com.dji.fh.feature.flightarea.service.FlightAreaOperationNotSupportedException;
import com.dji.fh.feature.flightarea.service.FlightAreaService;
import com.dji.fh.feature.flightarea.service.FlightAreaUpstreamException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Optional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * FlightAreaController 异常 → HTTP 状态码映射测试（standalone MockMvc + 服务替身）。
 *
 * @author DJI DevKit Team
 */
class FlightAreaControllerErrorHandlingTest {

    private static final String BASE = "/api/v1/flight-areas";
    private static final String POLYGON_BODY = """
            {"name":"a","type":"nfz","content":{"type":"Feature"}}
            """;

    private final StubFlightAreaService stub = new StubFlightAreaService();
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new FlightAreaController(stub)).build();

    @Test
    void update_shouldReturn400WithReason_whenOperationNotSupported() throws Exception {
        stub.failure = new FlightAreaOperationNotSupportedException("底座不支持修改状态");

        mockMvc.perform(put(BASE + "/fa_1").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"disable\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("底座不支持修改状态"));
    }

    @Test
    void create_shouldReturn400_whenIllegalArgument() throws Exception {
        stub.failure = new IllegalArgumentException("content.geometry 不能为空");

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(POLYGON_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("content.geometry 不能为空"));
    }

    @Test
    void list_shouldReturn502_whenUpstreamFailed() throws Exception {
        stub.failure = FlightAreaUpstreamException.failed("查询飞行区域失败：timeout", null);

        mockMvc.perform(get(BASE))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("查询飞行区域失败：timeout"));
    }

    @Test
    void list_shouldReturnReasonPhrase_whenUpstreamMessageNull() throws Exception {
        stub.failure = FlightAreaUpstreamException.failed(null, null);

        mockMvc.perform(get(BASE))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("Bad Gateway"));
    }

    @Test
    void delete_shouldReturn503_whenUpstreamUnavailable() throws Exception {
        stub.failure = FlightAreaUpstreamException.unavailable("底座 SDK 未就绪", null);

        mockMvc.perform(delete(BASE + "/fa_1"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("底座 SDK 未就绪"));
    }

    @Test
    void capabilities_shouldReflectService_whenStatusNotEditable() throws Exception {
        stub.statusEditable = false;

        mockMvc.perform(get(BASE + "/capabilities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusEditable").value(false));
    }

    /**
     * 服务替身：预设 failure 时所有业务方法直接抛出该异常。
     */
    private static final class StubFlightAreaService implements FlightAreaService {

        private RuntimeException failure;
        private boolean statusEditable = true;

        private void throwIfFailing() {
            if (failure != null) {
                throw failure;
            }
        }

        @Override
        public List<FlightAreaItem> list(FlightAreaListRequest req) {
            throwIfFailing();
            return List.of();
        }

        @Override
        public FlightAreaItem create(CreateFlightAreaRequest req) {
            throwIfFailing();
            return null;
        }

        @Override
        public Optional<FlightAreaItem> update(String id, UpdateFlightAreaRequest req) {
            throwIfFailing();
            return Optional.empty();
        }

        @Override
        public boolean delete(String id) {
            throwIfFailing();
            return false;
        }

        @Override
        public boolean isStatusEditable() {
            return statusEditable;
        }
    }
}
