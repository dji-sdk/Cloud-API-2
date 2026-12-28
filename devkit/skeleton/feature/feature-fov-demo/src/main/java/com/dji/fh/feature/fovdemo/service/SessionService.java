// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo.service;

import com.dji.flighthubsdk.FlightHubSDK;
import org.springframework.stereotype.Service;

/** 浏览器 HttpSession 与 FHSDK 就绪标记（每个标签页一次 init）。 */
@Service
public class SessionService {

    private final SessionRegistry registry;

    public SessionService(SessionRegistry registry) {
        this.registry = registry;
    }

    public void initSession(String httpSessionId) {
        if (!FlightHubSDK.isInitialized()) {
            throw new IllegalStateException(
                    "FHSDK 尚未初始化，请确认 fh.skeleton.sdk.mode=sdk 且 kernel-real-sdk 已启动");
        }
        registry.markReady(httpSessionId);
    }

    public boolean isReady(String httpSessionId) {
        return registry.isReady(httpSessionId);
    }
}
