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

package com.dji.fh.feature.wayline;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * DeviceModelMapping 单元测试。
 *
 * <p>覆盖：已知三段码映射为机型/负载名称、未知码原样透传、null / 空白返回空串。
 *
 * @author DJI DevKit Team
 */
class DeviceModelMappingTest {

    @Test
    void nameOf_shouldReturnModelName_whenKnownDroneCode() {
        assertThat(DeviceModelMapping.nameOf("0-67-1")).isEqualTo("pm320");
    }

    @Test
    void nameOf_shouldReturnModelName_whenKnownCodeEa230t() {
        assertThat(DeviceModelMapping.nameOf("0-100-1")).isEqualTo("ea230t");
    }

    @Test
    void nameOf_shouldReturnModelName_whenKnownRelayCode() {
        assertThat(DeviceModelMapping.nameOf("6-610-0")).isEqualTo("ea610relay");
    }

    @Test
    void nameOf_shouldReturnModelName_whenKnownUppercaseCode() {
        assertThat(DeviceModelMapping.nameOf("0-77-3")).isEqualTo("WM265EA");
    }

    @Test
    void nameOf_shouldReturnPayloadName_whenKnownPayloadCode() {
        assertThat(DeviceModelMapping.nameOf("1-53-0")).isEqualTo("M30T");
    }

    @Test
    void nameOf_shouldReturnPayloadName_whenPayloadSubTypeNotListed() {
        // 平台只下发 subType=0 的负载码，实环境出现 1-53-2，需按 domain-type 兜底（HYAPP-203097）
        assertThat(DeviceModelMapping.nameOf("1-53-2")).isEqualTo("M30T");
    }

    @Test
    void nameOf_shouldReturnPayloadName_whenM4tdCameraCode() {
        assertThat(DeviceModelMapping.nameOf("1-99-2")).isEqualTo("M4TD");
    }

    @Test
    void nameOf_shouldReturnPayloadName_whenEa340tCameraCode() {
        assertThat(DeviceModelMapping.nameOf("1-122-2")).isEqualTo("EA340T");
    }

    @Test
    void nameOf_shouldReturnDroneName_whenDroneSubTypeNotListed() {
        // 机型同样走 domain-type 兜底：0-67-x 均属 pm320
        assertThat(DeviceModelMapping.nameOf("0-67-9")).isEqualTo("pm320");
    }

    @Test
    void nameOf_shouldReturnRawCode_whenUnknownCode() {
        // 清单未覆盖的 domain-type 原样透传，不退化为"未知"
        assertThat(DeviceModelMapping.nameOf("1-65533-0")).isEqualTo("1-65533-0");
    }

    @Test
    void nameOf_shouldReturnRawCode_whenMalformedCode() {
        assertThat(DeviceModelMapping.nameOf("not-a-code")).isEqualTo("not-a-code");
    }

    @Test
    void nameOf_shouldReturnEmpty_whenNull() {
        assertThat(DeviceModelMapping.nameOf(null)).isEmpty();
    }

    @Test
    void nameOf_shouldReturnEmpty_whenBlank() {
        assertThat(DeviceModelMapping.nameOf("   ")).isEmpty();
    }
}