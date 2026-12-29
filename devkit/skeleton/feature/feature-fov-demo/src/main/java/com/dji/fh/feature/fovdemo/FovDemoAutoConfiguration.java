// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo;

import com.dji.fh.feature.fovdemo.config.FovDemoControlProperties;
import com.dji.fh.feature.fovdemo.config.FovDemoLiveProperties;
import com.dji.fh.feature.fovdemo.config.FovDemoOryxProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * fov-demo feature 通用装配入口。
 *
 * <p>仅注册配置属性；SDK 相关 Bean 由 {@link FovDemoSdkAutoConfiguration} 在 sdk 模式下装配。
 *
 * @author DJI DevKit Team
 */
@AutoConfiguration
@ConditionalOnProperty(name = "fh.skeleton.feature.fov-demo.enabled", matchIfMissing = true)
@EnableConfigurationProperties({
        FovDemoOryxProperties.class,
        FovDemoLiveProperties.class,
        FovDemoControlProperties.class
})
public class FovDemoAutoConfiguration {
}
