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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * skeleton 飞行区域模型与底座 SDK bean 的双向转换。
 *
 * <p>对外 content 形状：{@code {type:"Feature", properties:{color, clampToGround, width}, geometry:{...}}}。
 * 唯一差异在圆形：skeleton 用 {@code coordinates:[lng,lat]}，SDK 用 {@code center:[lng,lat]}。
 * 写往底座（出站）的坐标只保留经纬度两个分量；底座返回（入站）的坐标原样透传，由前端只取前两个分量渲染。
 * 底座返回的创建/修改时间统一归一化为秒级 epoch。
 *
 * @author DJI DevKit Team
 */
final class FlightAreaSdkMapper {

    static final String GEOMETRY_POLYGON = "Polygon";
    static final String GEOMETRY_CIRCLE = "Circle";
    static final String GEOMETRY_POLYLINE = "Polyline";

    private static final Logger LOG = LoggerFactory.getLogger(FlightAreaSdkMapper.class);
    private static final String FEATURE = "Feature";
    private static final String KEY_TYPE = "type";
    private static final String KEY_PROPERTIES = "properties";
    private static final String KEY_GEOMETRY = "geometry";
    private static final String KEY_COORDINATES = "coordinates";
    private static final String KEY_RADIUS = "radius";
    private static final String KEY_COLOR = "color";
    private static final String KEY_CLAMP_TO_GROUND = "clampToGround";
    private static final String KEY_WIDTH = "width";
    /** 一个坐标点保留的分量数：经度、纬度 */
    private static final int LNG_LAT_SIZE = 2;
    /** 坐标点中经度分量的下标 */
    private static final int LNG_INDEX = 0;
    /** 坐标点中纬度分量的下标 */
    private static final int LAT_INDEX = 1;
    /** 经度绝对值上限 */
    private static final double MAX_LONGITUDE = 180.0;
    /** 纬度绝对值上限 */
    private static final double MAX_LATITUDE = 90.0;
    /** 异常信息中回显非法输入的最大长度，超出或非标量时只回显类型名 */
    private static final int MAX_ECHO_LENGTH = 32;
    /** 折线单条线最少点数 */
    private static final int MIN_POLYLINE_POINTS = 2;
    /** 折线单条线点数上限（不含）：底座要求少于 255 个点 */
    private static final int MAX_POINTS_EXCLUSIVE = 255;
    /** 折线缓冲宽度下限（米），同时是未提供宽度时的默认值 */
    private static final int MIN_POLYLINE_WIDTH = 10;
    /** 折线缓冲宽度上限（米） */
    private static final int MAX_POLYLINE_WIDTH = 100;
    private static final String MSG_POLYLINE_WIDTH = "禁降区折线宽度必须是 10~100 之间的整数（米）";
    private static final String MSG_GEOMETRY_TYPE_MISMATCH = "禁降区只能使用折线，作业区和限飞区只能使用多边形或圆形";

    private FlightAreaSdkMapper() {
    }

    /**
     * SDK 区域条目 → skeleton 区域条目。
     *
     * @param src SDK 返回的区域，可为 null
     * @return 转换结果；src 为 null 时返回空；类型无法识别或几何不可渲染时返回空并记 WARN
     */
    static Optional<FlightAreaItem> toItem(FlightAreaInfoItem src) {
        if (src == null) {
            return Optional.empty();
        }
        FlightAreaType type;
        try {
            type = FlightAreaType.fromValue(src.getType());
        } catch (IllegalArgumentException e) {
            LOG.warn("跳过无法识别类型的底座飞行区域: id={}, type={}", src.getId(), src.getType());
            return Optional.empty();
        }
        if (!isRenderable(src.getContent())) {
            LOG.warn("跳过几何不完整的底座飞行区域: id={}, geometryType={}",
                    src.getId(), src.getContent().getGeometry().getType());
            return Optional.empty();
        }
        return Optional.of(new FlightAreaItem(
                src.getId(),
                src.getName(),
                type,
                toStatus(src.getStatus()),
                toContentMap(src.getContent()),
                SdkBridge.normalizeToEpochSeconds(src.getCreatedTime()),
                src.getCreatedBy(),
                SdkBridge.normalizeToEpochSeconds(src.getUpdatedTime()),
                src.getUpdatedBy()
        ));
    }

    /**
     * 底座状态字符串 → 枚举（大小写不敏感）；无法识别时按启用处理（底座区域默认生效）。
     *
     * @param raw 底座返回的状态
     * @return 状态枚举
     */
    static FlightAreaStatus toStatus(String raw) {
        if (raw != null) {
            for (FlightAreaStatus status : FlightAreaStatus.values()) {
                if (status.getValue().equalsIgnoreCase(raw.trim())) {
                    return status;
                }
            }
        }
        LOG.warn("无法识别的底座飞行区域状态 {}，按启用处理", raw);
        return FlightAreaStatus.ENABLE;
    }

    /**
     * SDK 内容 → 对外 content Map。
     *
     * @param content SDK 内容，可为 null
     * @return content Map（null 时为空 Map）
     */
    static Map<String, Object> toContentMap(FlightAreasContentData content) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (content == null) {
            return map;
        }
        map.put(KEY_TYPE, content.getType() != null ? content.getType() : FEATURE);
        ContentsPropertyData properties = content.getProperties();
        if (properties != null) {
            map.put(KEY_PROPERTIES, toPropertiesMap(properties));
        }
        if (content.getGeometry() != null) {
            map.put(KEY_GEOMETRY, toGeometryMap(content.getGeometry()));
        }
        return map;
    }

    /**
     * 对外 content Map → SDK 内容。
     *
     * @param content 前端提交的 content
     * @return SDK 内容
     * @throws IllegalArgumentException content 或几何不合法
     */
    static FlightAreasContentData toSdkContent(Map<String, Object> content) {
        if (content == null) {
            throw new IllegalArgumentException("content 不能为空");
        }
        if (!(content.get(KEY_GEOMETRY) instanceof Map<?, ?> geometry)) {
            throw new IllegalArgumentException("content.geometry 不能为空");
        }
        FlightAreasContentData data = new FlightAreasContentData();
        data.setType(content.get(KEY_TYPE) instanceof String type && !type.isBlank() ? type : FEATURE);
        ContentsGeometryData sdkGeometry = toSdkGeometry(geometry);
        ContentsPropertyData properties = GEOMETRY_POLYLINE.equals(sdkGeometry.getType())
                ? toPolylineProperties(content.get(KEY_PROPERTIES))
                : toSdkProperties(content.get(KEY_PROPERTIES));
        if (properties != null) {
            data.setProperties(properties);
        }
        data.setGeometry(sdkGeometry);
        return data;
    }

    /**
     * 校验几何类型与区域类型匹配：禁降区只能是折线，限飞区与作业区只能是多边形或圆形。
     *
     * @param type    区域类型
     * @param content SDK 内容；content 或 geometry 为 null 时不校验
     * @throws IllegalArgumentException 几何类型与区域类型不匹配
     */
    static void requireGeometryMatchesType(FlightAreaType type, FlightAreasContentData content) {
        if (content == null || content.getGeometry() == null) {
            return;
        }
        String geometryType = content.getGeometry().getType();
        boolean matches = type == FlightAreaType.NOLAND
                ? GEOMETRY_POLYLINE.equals(geometryType)
                : GEOMETRY_POLYGON.equals(geometryType) || GEOMETRY_CIRCLE.equals(geometryType);
        if (!matches) {
            throw new IllegalArgumentException(MSG_GEOMETRY_TYPE_MISMATCH);
        }
    }

    /**
     * 判断底座返回的几何能否在前端渲染；无内容或无几何视为可渲染（保持透传）。
     */
    private static boolean isRenderable(FlightAreasContentData content) {
        if (content == null || content.getGeometry() == null) {
            return true;
        }
        ContentsGeometryData geometry = content.getGeometry();
        if (GEOMETRY_CIRCLE.equals(geometry.getType())) {
            return isFiniteCenter(geometry.getCenter()) && isFinitePositive(geometry.getRadius());
        }
        if (GEOMETRY_POLYGON.equals(geometry.getType())) {
            return geometry.getCoordinates() != null && !geometry.getCoordinates().isEmpty();
        }
        if (GEOMETRY_POLYLINE.equals(geometry.getType())) {
            return hasRenderableFirstLine(geometry.getCoordinates());
        }
        return true;
    }

    private static boolean hasRenderableFirstLine(List<List<List<Double>>> coordinates) {
        return coordinates != null && !coordinates.isEmpty()
                && coordinates.get(0) != null && coordinates.get(0).size() >= MIN_POLYLINE_POINTS;
    }

    private static boolean isFiniteCenter(List<Double> center) {
        if (center == null || center.size() < LNG_LAT_SIZE) {
            return false;
        }
        for (Double value : center) {
            if (value == null || !Double.isFinite(value)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isFinitePositive(double value) {
        return Double.isFinite(value) && value > 0;
    }

    private static Map<String, Object> toGeometryMap(ContentsGeometryData geometry) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(KEY_TYPE, geometry.getType());
        if (GEOMETRY_CIRCLE.equals(geometry.getType())) {
            map.put(KEY_COORDINATES, geometry.getCenter());
            map.put(KEY_RADIUS, geometry.getRadius());
        } else {
            map.put(KEY_COORDINATES, geometry.getCoordinates());
        }
        return map;
    }

    /**
     * SDK 样式属性 → 对外 properties Map；clampToGround 与 width 始终保留，color 仅在非空时保留。
     */
    private static Map<String, Object> toPropertiesMap(ContentsPropertyData properties) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (properties.getColor() != null) {
            map.put(KEY_COLOR, properties.getColor());
        }
        map.put(KEY_CLAMP_TO_GROUND, properties.isClampToGround());
        map.put(KEY_WIDTH, properties.getWidth());
        return map;
    }

    /**
     * 对外 properties → SDK 样式属性；color、clampToGround、width 均未提供时返回 null。
     */
    private static ContentsPropertyData toSdkProperties(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return null;
        }
        ContentsPropertyData properties = new ContentsPropertyData();
        boolean present = false;
        if (map.get(KEY_COLOR) instanceof String color) {
            properties.setColor(color);
            present = true;
        }
        if (map.get(KEY_CLAMP_TO_GROUND) instanceof Boolean clampToGround) {
            properties.setClampToGround(clampToGround);
            present = true;
        }
        if (map.get(KEY_WIDTH) instanceof Number width) {
            properties.setWidth(width.intValue());
            present = true;
        }
        return present ? properties : null;
    }

    /**
     * 折线的样式属性：width 缺省取默认值，提供时必须是 10~100 的整数；其余字段与其他几何一致。
     */
    private static ContentsPropertyData toPolylineProperties(Object raw) {
        ContentsPropertyData properties = toSdkProperties(raw);
        if (properties == null) {
            properties = new ContentsPropertyData();
        }
        Object width = raw instanceof Map<?, ?> map ? map.get(KEY_WIDTH) : null;
        properties.setWidth(width == null ? MIN_POLYLINE_WIDTH : toPolylineWidth(width));
        return properties;
    }

    private static int toPolylineWidth(Object raw) {
        if (!(raw instanceof Number number)) {
            throw new IllegalArgumentException(MSG_POLYLINE_WIDTH);
        }
        double value = number.doubleValue();
        if (!Double.isFinite(value) || value != Math.rint(value)
                || value < MIN_POLYLINE_WIDTH || value > MAX_POLYLINE_WIDTH) {
            throw new IllegalArgumentException(MSG_POLYLINE_WIDTH);
        }
        return (int) value;
    }

    private static ContentsGeometryData toSdkGeometry(Map<?, ?> geometry) {
        Object type = geometry.get(KEY_TYPE);
        ContentsGeometryData data = new ContentsGeometryData();
        if (GEOMETRY_POLYGON.equals(type)) {
            data.setType(GEOMETRY_POLYGON);
            data.setCoordinates(toRings(geometry.get(KEY_COORDINATES)));
            return data;
        }
        if (GEOMETRY_POLYLINE.equals(type)) {
            data.setType(GEOMETRY_POLYLINE);
            data.setCoordinates(toLines(geometry.get(KEY_COORDINATES)));
            return data;
        }
        if (GEOMETRY_CIRCLE.equals(type)) {
            data.setType(GEOMETRY_CIRCLE);
            data.setCenter(toLngLat(geometry.get(KEY_COORDINATES)));
            data.setRadius(toPositiveRadius(geometry.get(KEY_RADIUS)));
            return data;
        }
        throw new IllegalArgumentException("不支持的几何类型: " + echo(type));
    }

    private static List<List<List<Double>>> toRings(Object raw) {
        if (!(raw instanceof List<?> rings) || rings.isEmpty()) {
            throw new IllegalArgumentException("多边形 coordinates 不能为空");
        }
        List<List<List<Double>>> result = new ArrayList<>(rings.size());
        for (Object ring : rings) {
            if (!(ring instanceof List<?> positions) || positions.isEmpty()) {
                throw new IllegalArgumentException("多边形的环不能为空");
            }
            List<List<Double>> converted = new ArrayList<>(positions.size());
            for (Object position : positions) {
                converted.add(toLngLat(position));
            }
            result.add(converted);
        }
        return result;
    }

    private static List<List<List<Double>>> toLines(Object raw) {
        if (!(raw instanceof List<?> lines) || lines.isEmpty()) {
            throw new IllegalArgumentException("折线 coordinates 不能为空");
        }
        List<List<List<Double>>> result = new ArrayList<>(lines.size());
        for (Object line : lines) {
            if (!(line instanceof List<?> positions)
                    || positions.size() < MIN_POLYLINE_POINTS || positions.size() >= MAX_POINTS_EXCLUSIVE) {
                throw new IllegalArgumentException("折线每条线的点数必须不少于 " + MIN_POLYLINE_POINTS
                        + " 个且少于 " + MAX_POINTS_EXCLUSIVE + " 个");
            }
            List<List<Double>> converted = new ArrayList<>(positions.size());
            for (Object position : positions) {
                converted.add(toLngLat(position));
            }
            result.add(converted);
        }
        return result;
    }

    private static List<Double> toLngLat(Object raw) {
        if (!(raw instanceof List<?> values) || values.size() < LNG_LAT_SIZE) {
            throw new IllegalArgumentException("坐标必须包含经度和纬度");
        }
        double lng = toFiniteNumber(values.get(LNG_INDEX));
        double lat = toFiniteNumber(values.get(LAT_INDEX));
        if (Math.abs(lng) > MAX_LONGITUDE) {
            throw new IllegalArgumentException("经度超出范围: " + echo(values.get(LNG_INDEX)));
        }
        if (Math.abs(lat) > MAX_LATITUDE) {
            throw new IllegalArgumentException("纬度超出范围: " + echo(values.get(LAT_INDEX)));
        }
        List<Double> result = new ArrayList<>(LNG_LAT_SIZE);
        result.add(lng);
        result.add(lat);
        return result;
    }

    private static double toFiniteNumber(Object raw) {
        if (!(raw instanceof Number number)) {
            throw new IllegalArgumentException("坐标必须是数字: " + echo(raw));
        }
        if (!Double.isFinite(number.doubleValue())) {
            throw new IllegalArgumentException("坐标必须是有限数字: " + echo(raw));
        }
        return number.doubleValue();
    }

    private static double toPositiveRadius(Object raw) {
        if (!(raw instanceof Number number) || !isFinitePositive(number.doubleValue())) {
            throw new IllegalArgumentException("圆形 radius 必须为有限正数: " + echo(raw));
        }
        return number.doubleValue();
    }

    /**
     * 生成异常信息中的输入回显：数字与短字符串原样回显，其他对象只回显类型名，避免泄漏任意内容。
     */
    private static String echo(Object value) {
        if (value instanceof Number) {
            return String.valueOf(value);
        }
        if (value instanceof String text && text.length() <= MAX_ECHO_LENGTH) {
            return text;
        }
        return "<" + (value == null ? "null" : value.getClass().getSimpleName()) + ">";
    }
}
