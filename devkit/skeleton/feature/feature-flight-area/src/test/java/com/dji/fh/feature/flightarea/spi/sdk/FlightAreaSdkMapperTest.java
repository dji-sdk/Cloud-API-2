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

import com.dji.fh.feature.flightarea.model.FlightAreaItem;
import com.dji.fh.feature.flightarea.model.FlightAreaStatus;
import com.dji.fh.feature.flightarea.model.FlightAreaType;
import com.dji.flighthubsdk.bean.ContentsGeometryData;
import com.dji.flighthubsdk.bean.ContentsPropertyData;
import com.dji.flighthubsdk.bean.FlightAreaInfoItem;
import com.dji.flighthubsdk.bean.FlightAreasContentData;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * FlightAreaSdkMapper 单元测试（纯转换，不依赖 SDK 运行时）。
 *
 * @author DJI DevKit Team
 */
class FlightAreaSdkMapperTest {

    private static final List<List<List<Integer>>> RING = List.of(List.of(
            List.of(114, 22), List.of(115, 22), List.of(114, 23), List.of(114, 22)));

    private static Map<String, Object> polygonContent() {
        return Map.of("type", "Feature",
                "properties", Map.of("color", "#2D8CF0"),
                "geometry", Map.of("type", "Polygon", "coordinates", RING));
    }

    private static Map<String, Object> circleContent(Object radius) {
        Map<String, Object> geometry = new HashMap<>();
        geometry.put("type", "Circle");
        geometry.put("coordinates", List.of(114.06, 22.54));
        geometry.put("radius", radius);
        return Map.of("type", "Feature", "geometry", geometry);
    }

    private static Map<String, Object> polylineContent(Object coordinates, Map<String, Object> properties) {
        Map<String, Object> content = new HashMap<>();
        content.put("type", "Feature");
        if (properties != null) {
            content.put("properties", properties);
        }
        content.put("geometry", Map.of("type", "Polyline", "coordinates", coordinates));
        return content;
    }

    private static List<List<List<Object>>> lineOf(int pointCount) {
        List<List<Object>> line = new java.util.ArrayList<>();
        for (int i = 0; i < pointCount; i++) {
            line.add(List.of(114.0 + i * 0.0001, 22.0));
        }
        return List.of(line);
    }

    private static final List<List<List<Integer>>> LINE = List.of(List.of(List.of(114, 22), List.of(115, 23)));

    private static FlightAreasContentData contentWithGeometryType(String geometryType) {
        ContentsGeometryData geometry = new ContentsGeometryData();
        geometry.setType(geometryType);
        FlightAreasContentData content = new FlightAreasContentData();
        content.setGeometry(geometry);
        return content;
    }

    private static Map<String, Object> singlePositionPolygon(List<?> position) {
        return Map.of("geometry", Map.of("type", "Polygon", "coordinates", List.of(List.of(position))));
    }

    @Test
    void toSdkContent_shouldConvertPolygonCoordinatesToDoubles_whenPolygon() {
        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(polygonContent());

        assertThat(data.getType()).isEqualTo("Feature");
        assertThat(data.getGeometry().getType()).isEqualTo("Polygon");
        assertThat(data.getGeometry().getCoordinates().get(0)).hasSize(4);
        assertThat(data.getGeometry().getCoordinates().get(0).get(1)).containsExactly(115.0, 22.0);
    }

    @Test
    void toSdkContent_shouldMapCircleCoordinatesToCenter_whenCircle() {
        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(circleContent(500));

        assertThat(data.getGeometry().getType()).isEqualTo("Circle");
        assertThat(data.getGeometry().getCenter()).containsExactly(114.06, 22.54);
        assertThat(data.getGeometry().getRadius()).isEqualTo(500.0);
    }

    @Test
    void toSdkContent_shouldCopyColor_whenPropertiesPresent() {
        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(polygonContent());

        assertThat(data.getProperties().getColor()).isEqualTo("#2D8CF0");
    }

    @Test
    void toSdkContent_shouldDefaultFeatureType_whenTypeMissing() {
        Map<String, Object> content = Map.of("geometry", Map.of("type", "Polygon", "coordinates", RING));

        assertThat(FlightAreaSdkMapper.toSdkContent(content).getType()).isEqualTo("Feature");
    }

    @Test
    void toSdkContent_shouldThrow_whenGeometryMissing() {
        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(Map.of("type", "Feature")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("geometry");
    }

    @Test
    void toSdkContent_shouldThrow_whenContentNull() {
        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void toSdkContent_shouldThrow_whenGeometryTypeUnsupported() {
        Map<String, Object> content = Map.of("geometry", Map.of("type", "LineString", "coordinates", List.of()));

        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(content))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("LineString");
    }

    @Test
    void toSdkContent_shouldThrow_whenCircleRadiusNotPositive() {
        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(circleContent(0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("radius");
    }

    @Test
    void toSdkContent_shouldThrow_whenCoordinateNotNumber() {
        Map<String, Object> content = Map.of("geometry", Map.of("type", "Polygon",
                "coordinates", List.of(List.of(List.of("a", "b")))));

        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(content))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void toItem_shouldMapCircleCenterBackToCoordinates_whenCircle() {
        ContentsGeometryData geometry = new ContentsGeometryData();
        geometry.setType("Circle");
        geometry.setCenter(List.of(114.06, 22.54));
        geometry.setRadius(300);
        FlightAreaInfoItem src = infoItem("fa_c", "dfence", "enable", geometry);

        FlightAreaItem item = FlightAreaSdkMapper.toItem(src).orElseThrow();

        @SuppressWarnings("unchecked")
        Map<String, Object> geo = (Map<String, Object>) item.content().get("geometry");
        assertThat(geo).containsEntry("type", "Circle")
                .containsEntry("coordinates", List.of(114.06, 22.54))
                .containsEntry("radius", 300.0);
    }

    @Test
    void toSdkContent_shouldRoundTripCircle_whenContentFromToItem() {
        ContentsGeometryData geometry = new ContentsGeometryData();
        geometry.setType("Circle");
        geometry.setCenter(List.of(114.06, 22.54));
        geometry.setRadius(300);
        FlightAreaItem item = FlightAreaSdkMapper.toItem(infoItem("fa_rt", "dfence", "enable", geometry)).orElseThrow();

        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(item.content());

        assertThat(data.getGeometry().getType()).isEqualTo("Circle");
        assertThat(data.getGeometry().getCenter()).containsExactly(114.06, 22.54);
        assertThat(data.getGeometry().getRadius()).isEqualTo(300.0);
    }

    @Test
    void toItem_shouldMapMetaAndColor_whenPolygonWithColor() {
        ContentsGeometryData geometry = new ContentsGeometryData();
        geometry.setType("Polygon");
        geometry.setCoordinates(List.of(List.of(List.of(114.0, 22.0))));
        FlightAreaInfoItem src = infoItem("fa_p", "nfz", "disable", geometry);
        ContentsPropertyData properties = new ContentsPropertyData();
        properties.setColor("#FF0000");
        src.getContent().setProperties(properties);

        FlightAreaItem item = FlightAreaSdkMapper.toItem(src).orElseThrow();

        assertThat(item.id()).isEqualTo("fa_p");
        assertThat(item.type()).isEqualTo(FlightAreaType.NFZ);
        assertThat(item.status()).isEqualTo(FlightAreaStatus.DISABLE);
        assertThat(item.createdBy()).isEqualTo("alice");
        assertThat(item.content()).containsEntry("properties",
                Map.of("color", "#FF0000", "clampToGround", false, "width", 0));
    }

    @Test
    void toItem_shouldNormalizeTimesToSeconds_whenSdkReturnsMilliseconds() {
        FlightAreaInfoItem src = infoItem("fa_t", "nfz", "enable", null);
        src.setCreatedTime(1_700_000_000_000L);
        src.setUpdatedTime(1_700_000_123_456L);

        FlightAreaItem item = FlightAreaSdkMapper.toItem(src).orElseThrow();

        assertThat(item.createdTime()).isEqualTo(1_700_000_000L);
        assertThat(item.updatedTime()).isEqualTo(1_700_000_123L);
    }

    @Test
    void toItem_shouldKeepTimes_whenSdkReturnsSeconds() {
        FlightAreaInfoItem src = infoItem("fa_t", "nfz", "enable", null);
        src.setCreatedTime(1_700_000_000L);
        src.setUpdatedTime(1_700_000_123L);

        FlightAreaItem item = FlightAreaSdkMapper.toItem(src).orElseThrow();

        assertThat(item.createdTime()).isEqualTo(1_700_000_000L);
        assertThat(item.updatedTime()).isEqualTo(1_700_000_123L);
    }

    @Test
    void toContentMap_shouldIncludeClampToGroundAndWidth_whenPropertiesWithoutColor() {
        ContentsPropertyData properties = new ContentsPropertyData();
        properties.setClampToGround(true);
        properties.setWidth(3);
        FlightAreasContentData content = new FlightAreasContentData();
        content.setProperties(properties);

        Map<String, Object> map = FlightAreaSdkMapper.toContentMap(content);

        assertThat(map).containsEntry("properties", Map.of("clampToGround", true, "width", 3));
    }

    @Test
    void toContentMap_shouldOmitProperties_whenSdkPropertiesNull() {
        FlightAreasContentData content = new FlightAreasContentData();

        assertThat(FlightAreaSdkMapper.toContentMap(content)).doesNotContainKey("properties");
    }

    @Test
    void toSdkContent_shouldCopyClampToGroundAndWidth_whenPropertiesPresent() {
        Map<String, Object> content = Map.of(
                "properties", Map.of("clampToGround", true, "width", 4.0),
                "geometry", Map.of("type", "Polygon", "coordinates", RING));

        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(content);

        assertThat(data.getProperties()).isNotNull();
        assertThat(data.getProperties().isClampToGround()).isTrue();
        assertThat(data.getProperties().getWidth()).isEqualTo(4);
        assertThat(data.getProperties().getColor()).isNull();
    }

    @Test
    void toSdkContent_shouldRoundTripProperties_whenContentFromToItem() {
        ContentsGeometryData geometry = new ContentsGeometryData();
        geometry.setType("Polygon");
        geometry.setCoordinates(List.of(List.of(List.of(114.0, 22.0), List.of(114.1, 22.0), List.of(114.0, 22.1))));
        FlightAreaInfoItem src = infoItem("fa_rp", "nfz", "enable", geometry);
        src.getContent().setProperties(new ContentsPropertyData("#00FF00", 2, true));
        FlightAreaItem item = FlightAreaSdkMapper.toItem(src).orElseThrow();

        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(item.content());

        assertThat(data.getProperties().getColor()).isEqualTo("#00FF00");
        assertThat(data.getProperties().getWidth()).isEqualTo(2);
        assertThat(data.getProperties().isClampToGround()).isTrue();
    }

    @Test
    void toItem_shouldReturnEmpty_whenTypeUnknown() {
        Optional<FlightAreaItem> item = FlightAreaSdkMapper.toItem(infoItem("fa_x", "unknown", "enable", null));

        assertThat(item).isEmpty();
    }

    @Test
    void toSdkContent_shouldKeepOnlyLngLat_whenPositionHasAltitude() {
        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(singlePositionPolygon(List.of(114, 22, 50)));

        assertThat(data.getGeometry().getCoordinates().get(0).get(0)).containsExactly(114.0, 22.0);
    }

    @Test
    void toSdkContent_shouldThrow_whenLongitudeOutOfRange() {
        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(singlePositionPolygon(List.of(180.5, 22))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("经度超出范围");
    }

    @Test
    void toSdkContent_shouldThrow_whenLatitudeOutOfRange() {
        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(singlePositionPolygon(List.of(114, -90.5))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("纬度超出范围");
    }

    @Test
    void toSdkContent_shouldThrow_whenRadiusNotFinite() {
        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(circleContent(Double.NaN)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("radius");
    }

    @Test
    void toSdkContent_shouldNotEchoObject_whenCoordinateIsNestedObject() {
        Map<String, Object> nested = Map.of("secret", "do-not-echo");

        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(singlePositionPolygon(List.of(nested, 22))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("<")
                .hasMessageNotContaining(nested.toString())
                .hasMessageNotContaining("do-not-echo");
    }

    @Test
    void toItem_shouldReturnEmpty_whenSrcNull() {
        assertThat(FlightAreaSdkMapper.toItem(null)).isEmpty();
    }

    @Test
    void toItem_shouldReturnEmpty_whenCircleCenterMissing() {
        ContentsGeometryData geometry = new ContentsGeometryData();
        geometry.setType("Circle");
        geometry.setRadius(300);

        assertThat(FlightAreaSdkMapper.toItem(infoItem("fa_c", "dfence", "enable", geometry))).isEmpty();
    }

    @Test
    void toItem_shouldReturnEmpty_whenCircleRadiusNotPositive() {
        ContentsGeometryData geometry = new ContentsGeometryData();
        geometry.setType("Circle");
        geometry.setCenter(List.of(114.06, 22.54));
        geometry.setRadius(0);

        assertThat(FlightAreaSdkMapper.toItem(infoItem("fa_c", "dfence", "enable", geometry))).isEmpty();
    }

    @Test
    void toItem_shouldReturnEmpty_whenPolygonCoordinatesMissing() {
        ContentsGeometryData geometry = new ContentsGeometryData();
        geometry.setType("Polygon");

        assertThat(FlightAreaSdkMapper.toItem(infoItem("fa_p", "nfz", "enable", geometry))).isEmpty();
    }

    @Test
    void toSdkContent_shouldConvertPolylineCoordinatesToDoublesAndDefaultWidth_whenPolylineWithoutWidth() {
        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(
                polylineContent(LINE, Map.of("color", "#FF0000")));

        assertThat(data.getGeometry().getType()).isEqualTo("Polyline");
        assertThat(data.getGeometry().getCoordinates()).hasSize(1);
        assertThat(data.getGeometry().getCoordinates().get(0).get(1)).containsExactly(115.0, 23.0);
        assertThat(data.getProperties().getWidth()).isEqualTo(10);
        assertThat(data.getProperties().getColor()).isEqualTo("#FF0000");
    }

    @Test
    void toSdkContent_shouldDefaultWidth_whenPolylineWithoutProperties() {
        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(polylineContent(LINE, null));

        assertThat(data.getProperties()).isNotNull();
        assertThat(data.getProperties().getWidth()).isEqualTo(10);
    }

    @Test
    void toSdkContent_shouldKeepWidth_whenPolylineWidthInRange() {
        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(
                polylineContent(LINE, Map.of("width", 50)));

        assertThat(data.getProperties().getWidth()).isEqualTo(50);
    }

    @Test
    void toSdkContent_shouldAcceptIntegerValuedDouble_whenPolylineWidthIs50Point0() {
        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(
                polylineContent(LINE, Map.of("width", 50.0)));

        assertThat(data.getProperties().getWidth()).isEqualTo(50);
    }

    @Test
    void toSdkContent_shouldThrow_whenPolylineHasSinglePoint() {
        Map<String, Object> content = polylineContent(List.of(List.of(List.of(114, 22))), null);

        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(content))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("折线");
    }

    @Test
    void toSdkContent_shouldThrow_whenPolylineCoordinatesEmpty() {
        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(polylineContent(List.of(), null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("折线");
    }

    @Test
    void toSdkContent_shouldThrow_whenPolylineWidthOutOfRangeOrNotInteger() {
        for (Object width : new Object[] {5, 101, 10.5}) {
            Map<String, Object> content = polylineContent(LINE, Map.of("width", width));

            assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(content))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("禁降区折线宽度必须是 10~100 之间的整数（米）");
        }
    }

    @Test
    void toSdkContent_shouldThrow_whenPolylineWidthNotNumber() {
        Map<String, Object> content = polylineContent(LINE, Map.of("width", "50"));

        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(content))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("宽度");
    }

    @Test
    void toSdkContent_shouldAcceptBoundaryWidths_whenPolylineWidth10And100() {
        assertThat(FlightAreaSdkMapper.toSdkContent(polylineContent(LINE, Map.of("width", 10)))
                .getProperties().getWidth()).isEqualTo(10);
        assertThat(FlightAreaSdkMapper.toSdkContent(polylineContent(LINE, Map.of("width", 100)))
                .getProperties().getWidth()).isEqualTo(100);
    }

    @Test
    void toSdkContent_shouldThrow_whenPolylineHas255Points() {
        Map<String, Object> content = polylineContent(lineOf(255), null);

        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(content))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("255");
    }

    @Test
    void toSdkContent_shouldAccept_whenPolylineHas254Points() {
        FlightAreasContentData data = FlightAreaSdkMapper.toSdkContent(polylineContent(lineOf(254), null));

        assertThat(data.getGeometry().getCoordinates().get(0)).hasSize(254);
    }

    @Test
    void toSdkContent_shouldThrow_whenPolylinePointOutOfRange() {
        Map<String, Object> content = polylineContent(List.of(List.of(List.of(181, 22), List.of(114, 22))), null);

        assertThatThrownBy(() -> FlightAreaSdkMapper.toSdkContent(content))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("经度超出范围");
    }

    @Test
    void toSdkContent_shouldNotValidateWidthRange_whenPolygonWidthOutOfRange() {
        Map<String, Object> content = Map.of(
                "properties", Map.of("width", 5),
                "geometry", Map.of("type", "Polygon", "coordinates", RING));

        assertThat(FlightAreaSdkMapper.toSdkContent(content).getProperties().getWidth()).isEqualTo(5);
    }

    @Test
    void requireGeometryMatchesType_shouldThrow_whenNolandWithPolygon() {
        assertThatThrownBy(() -> FlightAreaSdkMapper.requireGeometryMatchesType(
                FlightAreaType.NOLAND, contentWithGeometryType("Polygon")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("禁降区只能使用折线");
    }

    @Test
    void requireGeometryMatchesType_shouldThrow_whenNolandWithCircle() {
        assertThatThrownBy(() -> FlightAreaSdkMapper.requireGeometryMatchesType(
                FlightAreaType.NOLAND, contentWithGeometryType("Circle")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void requireGeometryMatchesType_shouldPass_whenNolandWithPolyline() {
        FlightAreaSdkMapper.requireGeometryMatchesType(FlightAreaType.NOLAND, contentWithGeometryType("Polyline"));
    }

    @Test
    void requireGeometryMatchesType_shouldThrow_whenNfzWithPolyline() {
        assertThatThrownBy(() -> FlightAreaSdkMapper.requireGeometryMatchesType(
                FlightAreaType.NFZ, contentWithGeometryType("Polyline")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("作业区和限飞区只能使用多边形或圆形");
    }

    @Test
    void requireGeometryMatchesType_shouldPass_whenDfenceWithPolygonOrCircle() {
        FlightAreaSdkMapper.requireGeometryMatchesType(FlightAreaType.DFENCE, contentWithGeometryType("Polygon"));
        FlightAreaSdkMapper.requireGeometryMatchesType(FlightAreaType.DFENCE, contentWithGeometryType("Circle"));
    }

    @Test
    void requireGeometryMatchesType_shouldPass_whenContentOrGeometryNull() {
        FlightAreaSdkMapper.requireGeometryMatchesType(FlightAreaType.NOLAND, null);
        FlightAreaSdkMapper.requireGeometryMatchesType(FlightAreaType.NOLAND, new FlightAreasContentData());
    }

    @Test
    void toItem_shouldReturnEmpty_whenPolylineCoordinatesMissingOrEmpty() {
        ContentsGeometryData missing = new ContentsGeometryData();
        missing.setType("Polyline");
        ContentsGeometryData empty = new ContentsGeometryData();
        empty.setType("Polyline");
        empty.setCoordinates(List.of());

        assertThat(FlightAreaSdkMapper.toItem(infoItem("fa_l1", "noland", "enable", missing))).isEmpty();
        assertThat(FlightAreaSdkMapper.toItem(infoItem("fa_l2", "noland", "enable", empty))).isEmpty();
    }

    @Test
    void toItem_shouldReturnEmpty_whenPolylineFirstLineHasLessThanTwoPoints() {
        ContentsGeometryData noLine = new ContentsGeometryData();
        noLine.setType("Polyline");
        noLine.setCoordinates(List.of(List.of()));
        ContentsGeometryData onePoint = new ContentsGeometryData();
        onePoint.setType("Polyline");
        onePoint.setCoordinates(List.of(List.of(List.of(114.0, 22.0))));

        assertThat(FlightAreaSdkMapper.toItem(infoItem("fa_l3", "noland", "enable", noLine))).isEmpty();
        assertThat(FlightAreaSdkMapper.toItem(infoItem("fa_l4", "noland", "enable", onePoint))).isEmpty();
    }

    @Test
    void toItem_shouldPassThroughPolyline_whenPolylineValid() {
        ContentsGeometryData geometry = new ContentsGeometryData();
        geometry.setType("Polyline");
        List<List<List<Double>>> coordinates = List.of(List.of(List.of(114.0, 22.0), List.of(114.1, 22.1)));
        geometry.setCoordinates(coordinates);
        FlightAreaInfoItem src = infoItem("fa_l5", "noland", "enable", geometry);
        src.getContent().setProperties(new ContentsPropertyData("#FF0000", 30, false));

        FlightAreaItem item = FlightAreaSdkMapper.toItem(src).orElseThrow();

        assertThat(item.type()).isEqualTo(FlightAreaType.NOLAND);
        @SuppressWarnings("unchecked")
        Map<String, Object> geo = (Map<String, Object>) item.content().get("geometry");
        assertThat(geo).containsEntry("type", "Polyline").containsEntry("coordinates", coordinates);
        @SuppressWarnings("unchecked")
        Map<String, Object> props = (Map<String, Object>) item.content().get("properties");
        assertThat(props).containsEntry("width", 30);
    }

    @Test
    void toItem_shouldKeepItem_whenGeometryNull() {
        Optional<FlightAreaItem> item = FlightAreaSdkMapper.toItem(infoItem("fa_n", "nfz", "enable", null));

        assertThat(item).isPresent();
        assertThat(item.get().content()).doesNotContainKey("geometry");
    }

    @Test
    void toContentMap_shouldReturnEmptyMap_whenContentNull() {
        assertThat(FlightAreaSdkMapper.toContentMap(null)).isEmpty();
    }

    @Test
    void toStatus_shouldMatchCaseInsensitive_whenUpperCase() {
        assertThat(FlightAreaSdkMapper.toStatus("DISABLE")).isEqualTo(FlightAreaStatus.DISABLE);
    }

    @Test
    void toStatus_shouldFallbackToEnable_whenUnknownOrNull() {
        assertThat(FlightAreaSdkMapper.toStatus("active")).isEqualTo(FlightAreaStatus.ENABLE);
        assertThat(FlightAreaSdkMapper.toStatus(null)).isEqualTo(FlightAreaStatus.ENABLE);
    }

    private static FlightAreaInfoItem infoItem(String id, String type, String status, ContentsGeometryData geometry) {
        FlightAreasContentData content = new FlightAreasContentData();
        content.setType("Feature");
        content.setGeometry(geometry);
        FlightAreaInfoItem item = new FlightAreaInfoItem();
        item.setId(id);
        item.setName("区域-" + id);
        item.setType(type);
        item.setStatus(status);
        item.setContent(content);
        item.setCreatedBy("alice");
        item.setUpdatedBy("alice");
        return item;
    }
}
