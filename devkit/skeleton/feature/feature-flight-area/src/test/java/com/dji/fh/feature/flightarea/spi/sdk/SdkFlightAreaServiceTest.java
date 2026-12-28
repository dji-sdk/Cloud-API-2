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

package com.dji.fh.feature.flightarea.spi.sdk;

import com.dji.fh.feature.flightarea.model.CreateFlightAreaRequest;
import com.dji.fh.feature.flightarea.model.FlightAreaItem;
import com.dji.fh.feature.flightarea.model.FlightAreaListRequest;
import com.dji.fh.feature.flightarea.model.FlightAreaStatus;
import com.dji.fh.feature.flightarea.model.FlightAreaType;
import com.dji.fh.feature.flightarea.model.UpdateFlightAreaRequest;
import com.dji.fh.feature.flightarea.service.FlightAreaOperationNotSupportedException;
import com.dji.fh.feature.flightarea.service.FlightAreaUpstreamException;
import com.dji.fh.kernel.spi.auth.SecurityContext;
import com.dji.fh.kernel.spi.auth.SecurityContextHolder;
import com.dji.flighthubsdk.FlightHubCallback;
import com.dji.flighthubsdk.bean.ContentsGeometryData;
import com.dji.flighthubsdk.bean.CreateCustomizedFlightAreasParams;
import com.dji.flighthubsdk.bean.CreateFlightAreasResults;
import com.dji.flighthubsdk.bean.FlightAreaInfoItem;
import com.dji.flighthubsdk.bean.FlightAreasContentData;
import com.dji.flighthubsdk.bean.FlightHubError;
import com.dji.flighthubsdk.bean.GetCustomizedFlightAreasParams;
import com.dji.flighthubsdk.bean.GetFlightAreasResults;
import com.dji.flighthubsdk.bean.UpdateCustomizedFlightAreasParams;
import com.dji.flighthubsdk.bean.UpdateFlightAreasResults;
import com.dji.flighthubsdk.core.SafetyServiceModule;
import com.dji.flighthubsdk.generated.FlightHubSdkErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * SdkFlightAreaService 单元测试：mock SafetyServiceModule，验证参数透传、回查、拒绝与错误包装。
 *
 * @author DJI DevKit Team
 */
class SdkFlightAreaServiceTest {

    private static final String NEW_ID = "fa_new";
    private static final Map<String, Object> POLYGON_CONTENT = Map.of("type", "Feature",
            "geometry", Map.of("type", "Polygon", "coordinates", List.of(List.of(
                    List.of(114.0, 22.0), List.of(114.1, 22.0), List.of(114.0, 22.1), List.of(114.0, 22.0)))));

    private static final Map<String, Object> POLYLINE_CONTENT = Map.of("type", "Feature",
            "properties", Map.of("color", "#FF0000", "width", 30),
            "geometry", Map.of("type", "Polyline", "coordinates", List.of(List.of(
                    List.of(114.0, 22.0), List.of(114.1, 22.1)))));

    private SafetyServiceModule ssm;
    private SdkFlightAreaService service;

    @BeforeEach
    void setUp() {
        ssm = mock(SafetyServiceModule.class);
        service = new SdkFlightAreaService() {
            @Override
            SafetyServiceModule safetyModule() {
                return ssm;
            }
        };
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clear();
    }

    @Test
    void list_shouldPassFiltersAndPaging_whenFiltersGiven() {
        stubQuery();
        ArgumentCaptor<GetCustomizedFlightAreasParams> captor = ArgumentCaptor.forClass(GetCustomizedFlightAreasParams.class);

        service.list(new FlightAreaListRequest(FlightAreaType.NFZ, FlightAreaStatus.ENABLE, "测试", 2, 20));

        verify(ssm).getCustomizedFlightAreas(captor.capture(), any());
        GetCustomizedFlightAreasParams params = captor.getValue();
        assertThat(params.getType()).isEqualTo("nfz");
        assertThat(params.getStatus()).isEqualTo("enable");
        assertThat(params.getName()).isEqualTo("测试");
        assertThat(params.getPageIndex()).isEqualTo(2);
        assertThat(params.getPageSize()).isEqualTo(20);
    }

    @Test
    void list_shouldNotSetName_whenBlank() {
        stubQuery();
        ArgumentCaptor<GetCustomizedFlightAreasParams> captor = ArgumentCaptor.forClass(GetCustomizedFlightAreasParams.class);

        service.list(new FlightAreaListRequest(null, null, "  ", null, null));

        verify(ssm).getCustomizedFlightAreas(captor.capture(), any());
        // SDK 参数 bean 的 name 默认值为空串，表示不按名称过滤
        assertThat(captor.getValue().getName()).isEmpty();
        assertThat(captor.getValue().getPageIndex()).isEqualTo(1);
    }

    @Test
    void list_shouldMapItemsAndSkipUnknownType_whenSdkReturnsMixedTypes() {
        stubQuery(infoItem("fa_1", "nfz"), infoItem("fa_x", "unknown"));

        List<FlightAreaItem> items = service.list(new FlightAreaListRequest(null, null, null, null, null));

        assertThat(items).extracting(FlightAreaItem::id).containsExactly("fa_1");
    }

    @Test
    void list_shouldWrapAsUpstreamFailed_whenSdkThrowsSynchronously() {
        doThrow(new IllegalStateException("jni")).when(ssm)
                .getCustomizedFlightAreas(any(GetCustomizedFlightAreasParams.class), any());
        FlightAreaListRequest req = new FlightAreaListRequest(null, null, null, null, null);

        assertThatThrownBy(() -> service.list(req))
                .isInstanceOfSatisfying(FlightAreaUpstreamException.class, e -> {
                    assertThat(e.isUnavailable()).isFalse();
                    assertThat(e.getMessage()).contains("查询飞行区域失败").contains("jni");
                });
    }

    @Test
    void list_shouldPropagateUnavailable_whenSafetyModuleUnavailable() {
        SdkFlightAreaService notReady = new SdkFlightAreaService() {
            @Override
            SafetyServiceModule safetyModule() {
                throw FlightAreaUpstreamException.unavailable("底座 SDK 未就绪：x", null);
            }
        };
        FlightAreaListRequest req = new FlightAreaListRequest(null, null, null, null, null);

        assertThatThrownBy(() -> notReady.list(req))
                .isInstanceOfSatisfying(FlightAreaUpstreamException.class, e -> {
                    assertThat(e.isUnavailable()).isTrue();
                    assertThat(e.getMessage()).isEqualTo("底座 SDK 未就绪：x");
                });
    }

    @Test
    void create_shouldSendParamsAndReturnRequeriedItem_whenSdkSucceeds() {
        stubCreate(ok(), NEW_ID);
        stubQuery(infoItem(NEW_ID, "dfence"));
        ArgumentCaptor<CreateCustomizedFlightAreasParams> captor = ArgumentCaptor.forClass(CreateCustomizedFlightAreasParams.class);

        FlightAreaItem item = service.create(new CreateFlightAreaRequest("作业区", FlightAreaType.DFENCE, null, POLYGON_CONTENT));

        verify(ssm).createCustomizedFlightAreas(captor.capture(), any());
        assertThat(captor.getValue().getName()).isEqualTo("作业区");
        assertThat(captor.getValue().getType()).isEqualTo("dfence");
        assertThat(captor.getValue().getCreatedBy()).isEqualTo(SdkFlightAreaService.SYSTEM_USER);
        assertThat(captor.getValue().getContent().getGeometry().getType()).isEqualTo("Polygon");
        assertThat(item.id()).isEqualTo(NEW_ID);
    }

    @Test
    void create_shouldFallbackToRequest_whenRequeryEmpty() {
        stubCreate(ok(), NEW_ID);
        stubQuery();

        FlightAreaItem item = service.create(new CreateFlightAreaRequest("作业区", FlightAreaType.DFENCE, null, POLYGON_CONTENT));

        assertThat(item.id()).isEqualTo(NEW_ID);
        assertThat(item.name()).isEqualTo("作业区");
        assertThat(item.status()).isEqualTo(FlightAreaStatus.ENABLE);
    }

    @Test
    void create_shouldReturnFallbackItem_whenRequeryFailsAfterSuccess() {
        stubCreate(ok(), NEW_ID);
        stubQueryError();

        FlightAreaItem item = service.create(new CreateFlightAreaRequest("作业区", FlightAreaType.DFENCE, null, POLYGON_CONTENT));

        assertThat(item.id()).isEqualTo(NEW_ID);
        assertThat(item.name()).isEqualTo("作业区");
        assertThat(item.type()).isEqualTo(FlightAreaType.DFENCE);
        assertThat(item.status()).isEqualTo(FlightAreaStatus.ENABLE);
        assertThat(item.content()).isEqualTo(POLYGON_CONTENT);
    }

    @Test
    void create_shouldUsePrincipalAsCreator_whenAuthenticated() {
        SecurityContextHolder.set(authenticated("alice"));
        stubCreate(ok(), NEW_ID);
        stubQuery(infoItem(NEW_ID, "dfence"));
        ArgumentCaptor<CreateCustomizedFlightAreasParams> captor = ArgumentCaptor.forClass(CreateCustomizedFlightAreasParams.class);

        service.create(new CreateFlightAreaRequest("作业区", FlightAreaType.DFENCE, null, POLYGON_CONTENT));

        verify(ssm).createCustomizedFlightAreas(captor.capture(), any());
        assertThat(captor.getValue().getCreatedBy()).isEqualTo("alice");
    }

    @Test
    void create_shouldReject_whenStatusDisable() {
        CreateFlightAreaRequest req = new CreateFlightAreaRequest("x", FlightAreaType.NFZ, FlightAreaStatus.DISABLE, POLYGON_CONTENT);

        assertThatThrownBy(() -> service.create(req)).isInstanceOf(FlightAreaOperationNotSupportedException.class);
        verify(ssm, never()).createCustomizedFlightAreas(any(), any());
    }

    @Test
    void create_shouldThrowIllegalArgument_whenNameBlank() {
        CreateFlightAreaRequest req = new CreateFlightAreaRequest(" ", FlightAreaType.NFZ, null, POLYGON_CONTENT);

        assertThatThrownBy(() -> service.create(req)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void create_shouldWrapSdkError_asUpstreamFailed_whenSdkReturnsError() {
        stubCreate(new FlightHubError(FlightHubSdkErrorCode.ERROR_OPERATION_FAILED), NEW_ID);
        CreateFlightAreaRequest req = new CreateFlightAreaRequest("x", FlightAreaType.NFZ, null, POLYGON_CONTENT);

        assertThatThrownBy(() -> service.create(req))
                .isInstanceOfSatisfying(FlightAreaUpstreamException.class, e -> {
                    assertThat(e.isUnavailable()).isFalse();
                    assertThat(e.getMessage()).contains("创建飞行区域失败");
                });
    }

    @Test
    void create_shouldThrowUpstreamFailed_whenSdkReturnsBlankId() {
        stubCreate(ok(), " ");
        CreateFlightAreaRequest req = new CreateFlightAreaRequest("x", FlightAreaType.NFZ, null, POLYGON_CONTENT);

        assertThatThrownBy(() -> service.create(req))
                .isInstanceOfSatisfying(FlightAreaUpstreamException.class, e -> {
                    assertThat(e.isUnavailable()).isFalse();
                    assertThat(e.getMessage()).isEqualTo("创建飞行区域失败：底座未返回区域 ID");
                });
        verify(ssm, never()).getCustomizedFlightAreas(any(GetCustomizedFlightAreasParams.class), any());
    }

    @Test
    void create_shouldThrowUpstreamFailed_whenSdkReturnsNullResult() {
        doAnswer(inv -> {
            FlightHubCallback.CreateCustomizedFlightAreasCallback cb = inv.getArgument(1);
            cb.onResult(ok(), null);
            return null;
        }).when(ssm).createCustomizedFlightAreas(any(), any());
        CreateFlightAreaRequest req = new CreateFlightAreaRequest("x", FlightAreaType.NFZ, null, POLYGON_CONTENT);

        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(FlightAreaUpstreamException.class)
                .hasMessageContaining("底座未返回区域 ID");
    }

    @Test
    void create_shouldThrowIllegalArgumentAndNotCallSdk_whenNolandWithPolygon() {
        CreateFlightAreaRequest req = new CreateFlightAreaRequest("禁降", FlightAreaType.NOLAND, null, POLYGON_CONTENT);

        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("禁降区只能使用折线");
        verify(ssm, never()).createCustomizedFlightAreas(any(), any());
    }

    @Test
    void create_shouldSendPolylineAndWidth_whenNolandWithPolyline() {
        stubCreate(ok(), NEW_ID);
        stubQuery(infoItem(NEW_ID, "noland"));
        ArgumentCaptor<CreateCustomizedFlightAreasParams> captor = ArgumentCaptor.forClass(CreateCustomizedFlightAreasParams.class);

        service.create(new CreateFlightAreaRequest("禁降", FlightAreaType.NOLAND, null, POLYLINE_CONTENT));

        verify(ssm).createCustomizedFlightAreas(captor.capture(), any());
        assertThat(captor.getValue().getType()).isEqualTo("noland");
        assertThat(captor.getValue().getContent().getGeometry().getType()).isEqualTo("Polyline");
        assertThat(captor.getValue().getContent().getProperties().getWidth()).isEqualTo(30);
    }

    @Test
    void create_shouldThrowIllegalArgumentAndNotCallSdk_whenDfenceWithPolyline() {
        CreateFlightAreaRequest req = new CreateFlightAreaRequest("作业", FlightAreaType.DFENCE, null, POLYLINE_CONTENT);

        assertThatThrownBy(() -> service.create(req)).isInstanceOf(IllegalArgumentException.class);
        verify(ssm, never()).createCustomizedFlightAreas(any(), any());
    }

    @Test
    void update_shouldThrowIllegalArgumentAndNotCallSdk_whenNolandContentIsPolygon() {
        stubUpdate();
        stubQuery(infoItem("fa_1", "noland"));
        UpdateFlightAreaRequest req = new UpdateFlightAreaRequest(null, null, POLYGON_CONTENT);

        assertThatThrownBy(() -> service.update("fa_1", req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("禁降区只能使用折线");
        verify(ssm, never()).updateCustomizedFlightAreas(any(), any());
    }

    @Test
    void update_shouldSendPolyline_whenNolandContentIsPolyline() {
        stubUpdate();
        stubQuery(infoItem("fa_1", "noland"));
        ArgumentCaptor<UpdateCustomizedFlightAreasParams> captor = ArgumentCaptor.forClass(UpdateCustomizedFlightAreasParams.class);

        service.update("fa_1", new UpdateFlightAreaRequest(null, null, POLYLINE_CONTENT));

        verify(ssm).updateCustomizedFlightAreas(captor.capture(), any());
        assertThat(captor.getValue().getContent().getGeometry().getType()).isEqualTo("Polyline");
        assertThat(captor.getValue().getContent().getProperties().getWidth()).isEqualTo(30);
    }

    @Test
    void update_shouldReject_whenStatusPresent() {
        UpdateFlightAreaRequest req = new UpdateFlightAreaRequest(null, FlightAreaStatus.DISABLE, null);

        assertThatThrownBy(() -> service.update("fa_1", req)).isInstanceOf(FlightAreaOperationNotSupportedException.class);
        verify(ssm, never()).updateCustomizedFlightAreas(any(), any());
    }

    @Test
    void update_shouldSendBothFieldsAndReturnRequeriedItem_whenSdkSucceeds() {
        stubUpdate();
        stubQuery(infoItem("fa_1", "nfz"));
        ArgumentCaptor<UpdateCustomizedFlightAreasParams> captor = ArgumentCaptor.forClass(UpdateCustomizedFlightAreasParams.class);

        Optional<FlightAreaItem> item = service.update("fa_1", new UpdateFlightAreaRequest("新名称", null, null));

        verify(ssm).updateCustomizedFlightAreas(captor.capture(), any());
        assertThat(captor.getValue().getFlightAreaId()).isEqualTo("fa_1");
        assertThat(captor.getValue().getName()).isEqualTo("新名称");
        assertThat(captor.getValue().getContent()).isNotNull();
        assertThat(captor.getValue().getUpdateBy()).isEqualTo(SdkFlightAreaService.SYSTEM_USER);
        assertThat(item).map(FlightAreaItem::id).contains("fa_1");
    }

    @Test
    void update_shouldFillMissingNameFromCurrent_whenOnlyContentGiven() {
        stubUpdate();
        stubQuery(infoItem("fa_1", "nfz"));
        ArgumentCaptor<UpdateCustomizedFlightAreasParams> captor = ArgumentCaptor.forClass(UpdateCustomizedFlightAreasParams.class);

        service.update("fa_1", new UpdateFlightAreaRequest(null, null, POLYGON_CONTENT));

        verify(ssm).updateCustomizedFlightAreas(captor.capture(), any());
        assertThat(captor.getValue().getName()).isEqualTo("区域-fa_1");
        assertThat(captor.getValue().getContent().getGeometry().getType()).isEqualTo("Polygon");
        // 请求的多边形为 4 个点，当前区域为 3 个点
        assertThat(captor.getValue().getContent().getGeometry().getCoordinates().get(0)).hasSize(4);
    }

    @Test
    void update_shouldFillMissingContentFromCurrent_whenOnlyNameGiven() {
        stubUpdate();
        stubQuery(infoItem("fa_1", "nfz"));
        ArgumentCaptor<UpdateCustomizedFlightAreasParams> captor = ArgumentCaptor.forClass(UpdateCustomizedFlightAreasParams.class);

        service.update("fa_1", new UpdateFlightAreaRequest("新名称", null, null));

        verify(ssm).updateCustomizedFlightAreas(captor.capture(), any());
        assertThat(captor.getValue().getName()).isEqualTo("新名称");
        assertThat(captor.getValue().getContent().getGeometry().getType()).isEqualTo("Polygon");
        assertThat(captor.getValue().getContent().getGeometry().getCoordinates().get(0)).hasSize(3);
    }

    @Test
    void update_shouldThrowIllegalArgument_whenNothingToUpdate() {
        UpdateFlightAreaRequest req = new UpdateFlightAreaRequest(" ", null, null);

        assertThatThrownBy(() -> service.update("fa_1", req)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(ssm);
    }

    @Test
    void update_shouldReturnEmpty_whenAreaNotFound() {
        stubUpdate();
        stubQuery();

        assertThat(service.update("fa_gone", new UpdateFlightAreaRequest("n", null, null))).isEmpty();
        verify(ssm, never()).updateCustomizedFlightAreas(any(), any());
    }

    @Test
    void update_shouldReturnMergedItem_whenRequeryMissesAfterSuccess() {
        stubUpdate();
        stubQueries(List.of(infoItem("fa_1", "nfz")), List.of());

        Optional<FlightAreaItem> item = service.update("fa_1", new UpdateFlightAreaRequest("新名称", null, null));

        assertThat(item).isPresent();
        assertThat(item.get().id()).isEqualTo("fa_1");
        assertThat(item.get().name()).isEqualTo("新名称");
        assertThat(item.get().type()).isEqualTo(FlightAreaType.NFZ);
        assertThat(item.get().content()).containsKey("geometry");
        assertThat(item.get().updatedBy()).isEqualTo(SdkFlightAreaService.SYSTEM_USER);
        assertThat(item.get().updatedTime()).isPositive();
    }

    @Test
    void update_shouldReturnMergedItem_whenRequeryFailsAfterSuccess() {
        stubUpdate();
        stubQueriesThenError(List.of(infoItem("fa_1", "nfz")));

        Optional<FlightAreaItem> item = service.update("fa_1", new UpdateFlightAreaRequest("新名称", null, null));

        verify(ssm).updateCustomizedFlightAreas(any(), any());
        assertThat(item).isPresent();
        assertThat(item.get().id()).isEqualTo("fa_1");
        assertThat(item.get().name()).isEqualTo("新名称");
        assertThat(item.get().type()).isEqualTo(FlightAreaType.NFZ);
        assertThat(item.get().content()).containsKey("geometry");
    }

    @Test
    void update_shouldPropagateUpstreamError_whenPreReadFails() {
        stubUpdate();
        stubQueryError();
        UpdateFlightAreaRequest req = new UpdateFlightAreaRequest("新名称", null, null);

        assertThatThrownBy(() -> service.update("fa_1", req))
                .isInstanceOfSatisfying(FlightAreaUpstreamException.class,
                        e -> assertThat(e.getMessage()).contains("查询飞行区域失败"));
        verify(ssm, never()).updateCustomizedFlightAreas(any(), any());
    }

    @Test
    void findById_shouldFilterById_whenSdkIgnoresIdsFilter() {
        stubCreate(ok(), NEW_ID);
        stubQuery(infoItem("fa_other", "nfz"), infoItem(NEW_ID, "dfence"));
        ArgumentCaptor<GetCustomizedFlightAreasParams> captor = ArgumentCaptor.forClass(GetCustomizedFlightAreasParams.class);

        FlightAreaItem item = service.create(new CreateFlightAreaRequest("作业区", FlightAreaType.DFENCE, null, POLYGON_CONTENT));

        assertThat(item.id()).isEqualTo(NEW_ID);
        verify(ssm).getCustomizedFlightAreas(captor.capture(), any());
        assertThat(captor.getValue().getIds()).containsExactly(NEW_ID);
        assertThat(captor.getValue().getPageIndex()).isEqualTo(1);
        assertThat(captor.getValue().getPageSize()).isEqualTo(200);
    }

    @Test
    void delete_shouldReturnTrue_whenSdkSucceeds() {
        stubDelete(ok());

        assertThat(service.delete("fa_1")).isTrue();
        verify(ssm).deleteCustomizedFlightAreas(eq("fa_1"), any());
    }

    @Test
    void delete_shouldWrapSdkError_asUpstreamFailed_whenSdkReturnsError() {
        stubDelete(new FlightHubError(FlightHubSdkErrorCode.ERROR_OPERATION_FAILED));

        assertThatThrownBy(() -> service.delete("fa_1")).isInstanceOf(FlightAreaUpstreamException.class);
    }

    @Test
    void isStatusEditable_shouldReturnFalse_whenSdkMode() {
        assertThat(service.isStatusEditable()).isFalse();
    }

    private static FlightHubError ok() {
        return new FlightHubError(FlightHubSdkErrorCode.SUCCESS);
    }

    private void stubQuery(FlightAreaInfoItem... items) {
        stubQueries(List.of(items));
    }

    /**
     * 按调用顺序依次返回各次查询结果；调用次数超出时重复最后一次结果。
     */
    @SafeVarargs
    private void stubQueries(List<FlightAreaInfoItem>... responses) {
        AtomicInteger calls = new AtomicInteger();
        doAnswer(inv -> {
            int index = Math.min(calls.getAndIncrement(), responses.length - 1);
            GetFlightAreasResults results = new GetFlightAreasResults();
            results.setList(new ArrayList<>(responses[index]));
            FlightHubCallback.GetCustomizedFlightAreasCallback cb = inv.getArgument(1);
            cb.onResult(ok(), results);
            return null;
        }).when(ssm).getCustomizedFlightAreas(any(GetCustomizedFlightAreasParams.class), any());
    }

    /**
     * 每次查询都返回底座错误。
     */
    private void stubQueryError() {
        stubQueriesThenError();
    }

    /**
     * 按调用顺序依次返回给定的查询结果，之后的查询全部返回底座错误。
     */
    @SafeVarargs
    private void stubQueriesThenError(List<FlightAreaInfoItem>... responses) {
        AtomicInteger calls = new AtomicInteger();
        doAnswer(inv -> {
            int index = calls.getAndIncrement();
            FlightHubCallback.GetCustomizedFlightAreasCallback cb = inv.getArgument(1);
            if (index < responses.length) {
                GetFlightAreasResults results = new GetFlightAreasResults();
                results.setList(new ArrayList<>(responses[index]));
                cb.onResult(ok(), results);
            } else {
                cb.onResult(new FlightHubError(FlightHubSdkErrorCode.ERROR_OPERATION_FAILED), null);
            }
            return null;
        }).when(ssm).getCustomizedFlightAreas(any(GetCustomizedFlightAreasParams.class), any());
    }

    private void stubCreate(FlightHubError error, String id) {
        CreateFlightAreasResults result = new CreateFlightAreasResults();
        result.setId(id);
        doAnswer(inv -> {
            FlightHubCallback.CreateCustomizedFlightAreasCallback cb = inv.getArgument(1);
            cb.onResult(error, result);
            return null;
        }).when(ssm).createCustomizedFlightAreas(any(), any());
    }

    private void stubUpdate() {
        doAnswer(inv -> {
            FlightHubCallback.UpdateCustomizedFlightAreasCallback cb = inv.getArgument(1);
            cb.onResult(ok(), new UpdateFlightAreasResults());
            return null;
        }).when(ssm).updateCustomizedFlightAreas(any(), any());
    }

    private void stubDelete(FlightHubError error) {
        doAnswer(inv -> {
            FlightHubCallback.ResultCallbackWithError cb = inv.getArgument(1);
            cb.onResult(error);
            return null;
        }).when(ssm).deleteCustomizedFlightAreas(any(), any());
    }

    private static FlightAreaInfoItem infoItem(String id, String type) {
        ContentsGeometryData geometry = new ContentsGeometryData();
        geometry.setType("Polygon");
        geometry.setCoordinates(List.of(List.of(List.of(114.0, 22.0), List.of(114.1, 22.0), List.of(114.0, 22.0))));
        FlightAreasContentData content = new FlightAreasContentData();
        content.setType("Feature");
        content.setGeometry(geometry);
        FlightAreaInfoItem item = new FlightAreaInfoItem();
        item.setId(id);
        item.setName("区域-" + id);
        item.setType(type);
        item.setStatus("enable");
        item.setContent(content);
        return item;
    }

    private static SecurityContext authenticated(String principalId) {
        return new SecurityContext() {
            @Override
            public String principalId() {
                return principalId;
            }

            @Override
            public Set<String> roles() {
                return Set.of();
            }

            @Override
            public Map<String, Object> attributes() {
                return Map.of();
            }
        };
    }
}
