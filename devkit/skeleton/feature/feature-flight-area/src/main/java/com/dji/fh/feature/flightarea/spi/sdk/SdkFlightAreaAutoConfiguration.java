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

import com.dji.fh.feature.flightarea.FlightAreaAutoConfiguration;
import com.dji.fh.feature.flightarea.service.FlightAreaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * SDK 模式下的飞行区域服务自动装配（以底座为准）。
 *
 * <p>仅当 {@code fh.skeleton.sdk.mode=sdk} 且 SDK 类存在于 classpath 时装配；
 * 先于 {@link FlightAreaAutoConfiguration} 处理，使默认的 JPA 实现通过
 * {@code @ConditionalOnMissingBean} 自动退让。
 *
 * <p>Bean 方法额外受 {@code fh.skeleton.feature.flight-area.enabled} 开关约束（默认开启），
 * 与 {@link FlightAreaAutoConfiguration} 保持一致，避免 feature 被禁用时仍注册孤立的 SDK 服务 Bean。
 * 由于类级 {@code @ConditionalOnProperty} 不可重复声明，该条件放在 Bean 方法上。
 *
 * @author DJI DevKit Team
 */
@AutoConfiguration(before = FlightAreaAutoConfiguration.class)
@ConditionalOnProperty(name = SdkFlightAreaAutoConfiguration.SDK_MODE_PROPERTY,
        havingValue = SdkFlightAreaAutoConfiguration.SDK_MODE_VALUE)
@ConditionalOnClass(name = SdkFlightAreaAutoConfiguration.SDK_ENTRY_CLASS)
public class SdkFlightAreaAutoConfiguration {

    /** SDK 运行模式配置项 */
    static final String SDK_MODE_PROPERTY = "fh.skeleton.sdk.mode";

    /** 启用真实 SDK 的模式取值 */
    static final String SDK_MODE_VALUE = "sdk";

    /** SDK 入口类全限定名，用于 classpath 探测 */
    static final String SDK_ENTRY_CLASS = "com.dji.flighthubsdk.FlightHubSDK";

    /** 飞行区域 feature 开关配置项 */
    static final String FEATURE_ENABLED_PROPERTY = "fh.skeleton.feature.flight-area.enabled";

    /** feature 开关的启用取值 */
    static final String FEATURE_ENABLED_VALUE = "true";

    private static final Logger LOG = LoggerFactory.getLogger(SdkFlightAreaAutoConfiguration.class);

    /**
     * 注册 SDK 模式下的飞行区域服务。
     *
     * @return SdkFlightAreaService 实例
     */
    @Bean
    @ConditionalOnProperty(name = FEATURE_ENABLED_PROPERTY, havingValue = FEATURE_ENABLED_VALUE,
            matchIfMissing = true)
    public FlightAreaService flightAreaService() {
        LOG.info("空域管理使用底座实现（SdkFlightAreaService），数据以 FlightHub 平台为准");
        return new SdkFlightAreaService();
    }
}
