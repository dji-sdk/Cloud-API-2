// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

/**
 * fov-demo SDK 模式装配。
 *
 * <p>仅当 {@code fh.skeleton.sdk.mode=sdk} 且 SDK 在 classpath 时装配 controller/service/websocket。
 * mock 模式下整个 feature 不装配，避免影响 skeleton mock 构建。
 *
 * @author DJI DevKit Team
 */
@AutoConfiguration(after = FovDemoAutoConfiguration.class)
@ConditionalOnProperty(name = "fh.skeleton.sdk.mode", havingValue = "sdk")
@ConditionalOnClass(name = "com.dji.flighthubsdk.FlightHubSDK")
@ComponentScan(
        basePackages = "com.dji.fh.feature.fovdemo",
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {FovDemoAutoConfiguration.class, FovDemoSdkAutoConfiguration.class}
        )
)
public class FovDemoSdkAutoConfiguration {
}
