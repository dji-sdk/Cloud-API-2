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

package com.dji.fh.feature.dashboard.spi.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/**
 * 设备库配置归一化、绑定与脱敏测试。
 *
 * @author DJI DevKit Team
 */
class DashboardInventoryPropertiesTest {

    @Test
    void constructor_shouldNormalize_whenValuesNullOrBlank() {
        DashboardInventoryProperties defaults = new DashboardInventoryProperties(null, null, null, null, null);
        assertThat(defaults.address()).isEmpty();
        assertThat(defaults.port()).isEqualTo("443");
        assertThat(defaults.authHeaderKey()).isEmpty();
        assertThat(defaults.authHeaderValue()).isEmpty();
        assertThat(defaults.trustedCertPath()).isEmpty();
        assertThat(new DashboardInventoryProperties(" ", " ", " ", "", " ")).isEqualTo(defaults);
    }

    @Test
    void constructor_shouldPreserveCredential_whenTrimmingOtherFields() {
        DashboardInventoryProperties properties = new DashboardInventoryProperties(
                " gateway.example ", " 8443 ", " user_id ", " opaque credential ", " /tmp/ca.pem ");
        assertThat(properties.address()).isEqualTo("gateway.example");
        assertThat(properties.port()).isEqualTo("8443");
        assertThat(properties.authHeaderKey()).isEqualTo("user_id");
        assertThat(properties.authHeaderValue()).isEqualTo(" opaque credential ");
        assertThat(properties.trustedCertPath()).isEqualTo("/tmp/ca.pem");
        assertThat(properties.toString()).isEqualTo("DashboardInventoryProperties[redacted]");
    }

    @Test
    void bind_shouldUseInventoryPrefix_whenPropertiesProvided() {
        String prefix = "fh.skeleton.feature.dashboard.inventory";
        Binder binder = new Binder(new MapConfigurationPropertySource(Map.of(
                prefix + ".address", "gateway.example", prefix + ".auth-header-key", "user_id",
                prefix + ".auth-header-value", "test-credential", prefix + ".trusted-cert-path", "/tmp/ca.pem")));
        DashboardInventoryProperties properties = binder.bind(prefix,
                Bindable.of(DashboardInventoryProperties.class)).get();
        assertThat(properties).isEqualTo(new DashboardInventoryProperties(
                "gateway.example", "443", "user_id", "test-credential", "/tmp/ca.pem"));
        assertThat(properties.toString()).doesNotContain("test-credential", "user_id", "gateway.example", "/tmp");
    }
}
