// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo.mapper;

import com.dji.flighthubsdk.bean.AircraftAttitude;
import com.dji.flighthubsdk.bean.AircraftBatteryInfo;
import com.dji.flighthubsdk.bean.AircraftLocation;
import com.dji.flighthubsdk.bean.AircraftPayloadGimbalAttitude;
import com.dji.flighthubsdk.bean.AircraftPayloadsGimbalAttitude;
import com.dji.flighthubsdk.bean.AircraftPayloadsOsdInfo;
import com.dji.flighthubsdk.bean.AircraftSpeed;
import com.dji.flighthubsdk.bean.AircraftWindSpeed;
import com.dji.flighthubsdk.bean.ArSeiInfo;
import com.dji.flighthubsdk.bean.CameraMeasureTarget;
import com.dji.flighthubsdk.bean.DockLocation;
import com.dji.flighthubsdk.bean.FovSeiInfo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TelemetryMapperTest {

    @Test
    void location_shouldMapFields() {
        AircraftLocation loc = new AircraftLocation();
        loc.setLatitude(22.5);
        loc.setLongitude(113.9);
        loc.setHeight(100);
        loc.setElevation(12);

        Map<String, Object> map = TelemetryMapper.location(loc);

        assertThat(map).containsEntry("latitude", 22.5)
                .containsEntry("longitude", 113.9)
                .containsEntry("height", 100.0)
                .containsEntry("elevation", 12.0);
    }

    @Test
    void attitude_shouldMapFields() {
        AircraftAttitude att = new AircraftAttitude();
        att.setAttitudeHead(10);
        att.setAttitudePitch(20);
        att.setAttitudeRoll(30);

        assertThat(TelemetryMapper.attitude(att))
                .containsEntry("attitudeHead", 10.0)
                .containsEntry("attitudePitch", 20.0)
                .containsEntry("attitudeRoll", 30.0);
    }

    @Test
    void speed_shouldMapFields() {
        AircraftSpeed speed = new AircraftSpeed();
        speed.setHorizontalSpeed(5);
        speed.setVerticalSpeed(1);

        assertThat(TelemetryMapper.speed(speed))
                .containsEntry("horizontalSpeed", 5.0)
                .containsEntry("verticalSpeed", 1.0);
    }

    @Test
    void battery_shouldMapFields() {
        AircraftBatteryInfo battery = new AircraftBatteryInfo();
        battery.setCapacityPercent(80);
        battery.setRemainFlightTime(1200);
        battery.setReturnHomePower(30);
        battery.setLandingPower(15);

        assertThat(TelemetryMapper.battery(battery))
                .containsEntry("capacityPercent", 80)
                .containsEntry("remainFlightTime", 1200)
                .containsEntry("returnHomePower", 30)
                .containsEntry("landingPower", 15);
    }

    @Test
    void wind_shouldMapFields() {
        AircraftWindSpeed wind = new AircraftWindSpeed();
        wind.setWindSpeed(3.5);
        wind.setWindDirection(4);

        assertThat(TelemetryMapper.wind(wind))
                .containsEntry("windSpeed", 3.5)
                .containsEntry("windDirection", 4);
    }

    @Test
    void dockLocation_shouldMapFields() {
        DockLocation loc = new DockLocation();
        loc.setLatitude(22.5);
        loc.setLongitude(113.9);
        loc.setHeight(10);
        loc.setHeading(90);

        assertThat(TelemetryMapper.dockLocation(loc))
                .containsEntry("latitude", 22.5)
                .containsEntry("longitude", 113.9)
                .containsEntry("height", 10.0)
                .containsEntry("heading", 90.0);
    }

    @Test
    void gimbalAttitude_shouldMapPayloads() {
        AircraftPayloadGimbalAttitude payload = new AircraftPayloadGimbalAttitude();
        payload.setPayloadIndex("81-0-0");
        payload.setGimbalPitch(-30);
        payload.setGimbalRoll(1);
        payload.setGimbalYaw(2);
        AircraftPayloadsGimbalAttitude gimbal = new AircraftPayloadsGimbalAttitude();
        gimbal.setPayloadsGimbalAttitude(List.of(payload));

        Map<String, Object> map = TelemetryMapper.gimbalAttitude(gimbal);

        assertThat(map.get("payloads")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
                .hasSize(1);
    }

    @Test
    void gimbalAttitude_shouldHandleNullPayloadList() {
        AircraftPayloadsGimbalAttitude gimbal = new AircraftPayloadsGimbalAttitude();
        gimbal.setPayloadsGimbalAttitude(null);

        assertThat(TelemetryMapper.gimbalAttitude(gimbal).get("payloads"))
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
                .isEmpty();
    }

    @Test
    void measureTarget_shouldMapFields() {
        CameraMeasureTarget target = new CameraMeasureTarget();
        target.setPayloadIndex("81-0-0");
        target.setLatitude(22.5);
        target.setLongitude(113.9);
        target.setAltitude(100);
        target.setDistance(50);
        target.setLaserMeasureState(1);

        assertThat(TelemetryMapper.measureTarget(target))
                .containsEntry("payloadIndex", "81-0-0")
                .containsEntry("latitude", 22.5)
                .containsEntry("longitude", 113.9)
                .containsEntry("altitude", 100.0)
                .containsEntry("distance", 50.0)
                .containsEntry("laserMeasureState", 1);
    }

    @Test
    void measureTargetFromOsd_shouldMapFields() {
        AircraftPayloadsOsdInfo osd = new AircraftPayloadsOsdInfo();
        osd.setPayloadIndex("81-0-0");
        osd.setMeasureTargetLatitude(22.5);
        osd.setMeasureTargetLongitude(113.9);
        osd.setMeasureTargetAltitude(100);
        osd.setMeasureTargetDistance(50);
        osd.setMeasureTargetErrorState(2);

        assertThat(TelemetryMapper.measureTargetFromOsd(osd))
                .containsEntry("payloadIndex", "81-0-0")
                .containsEntry("latitude", 22.5)
                .containsEntry("longitude", 113.9)
                .containsEntry("altitude", 100.0)
                .containsEntry("distance", 50.0)
                .containsEntry("laserMeasureState", 2);
    }

    @Test
    void measureTarget_shouldMapNullPayloadIndexToEmpty() {
        CameraMeasureTarget target = new CameraMeasureTarget();
        target.setPayloadIndex(null);

        assertThat(TelemetryMapper.measureTarget(target)).containsEntry("payloadIndex", "");
    }

    @Test
    void sei_shouldReturnEmptyMap_whenBothNull() {
        assertThat(TelemetryMapper.sei(null, null)).isEmpty();
    }

    @Test
    void sei_shouldMergeArAndFov() {
        ArSeiInfo ar = new ArSeiInfo();
        ar.setCameraYaw(1);
        ar.setCameraPitch(2);
        ar.setCameraRoll(3);
        ar.setLatitude(4);
        ar.setLongitude(5);
        ar.setAltitude(6);
        FovSeiInfo fov = new FovSeiInfo();
        fov.setFovHorizontal(60);
        fov.setFovVertical(40);
        fov.setCurActualFocalLength(24);

        Map<String, Object> map = TelemetryMapper.sei(ar, fov);

        assertThat(map).containsEntry("cameraYaw", 1.0)
                .containsEntry("cameraPitch", 2.0)
                .containsEntry("cameraRoll", 3.0)
                .containsEntry("latitude", 4)
                .containsEntry("longitude", 5)
                .containsEntry("altitude", 6)
                .containsEntry("fovHorizontal", 60L)
                .containsEntry("fovVertical", 40L)
                .containsEntry("curActualFocalLength", 24L);
    }
}
