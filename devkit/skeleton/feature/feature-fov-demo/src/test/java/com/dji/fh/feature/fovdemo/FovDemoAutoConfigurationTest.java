// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class FovDemoAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FovDemoAutoConfiguration.class));

    @Test
    void shouldLoadByDefault() {
        runner.run(ctx -> assertThat(ctx).hasNotFailed()
                .hasSingleBean(FovDemoAutoConfiguration.class));
    }

    @Test
    void shouldNotLoadWhenDisabled() {
        runner.withPropertyValues("fh.skeleton.feature.fov-demo.enabled=false")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(FovDemoAutoConfiguration.class));
    }

    @Test
    void importsFile_shouldBePackagedAtSpringBootStandardPath() throws Exception {
        String resource = "META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports";
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as("AutoConfiguration.imports 必须位于 jar 的标准路径").isNotNull();
            String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertThat(content).contains(
                    "com.dji.fh.feature.fovdemo.FovDemoAutoConfiguration",
                    "com.dji.fh.feature.fovdemo.FovDemoSdkAutoConfiguration");
        }
    }
}
