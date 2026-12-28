// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo.service;

import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * HttpSession 销毁时释放 fov-demo 的设备运行时资源。
 *
 * <p>浏览器标签页直接关闭时不会调用 DELETE /live/stop 或 /devices/select，
 * 通过该监听器触发 deselect，停止 live/ffmpeg/OSD/DRC 订阅，避免资源泄漏。
 *
 * @author DJI DevKit Team
 */
@Component
public class FovDemoSessionListener implements HttpSessionListener {

    private static final Logger LOG = LoggerFactory.getLogger(FovDemoSessionListener.class);

    private final DeviceSessionService deviceSessionService;
    private final SessionRegistry registry;

    public FovDemoSessionListener(DeviceSessionService deviceSessionService, SessionRegistry registry) {
        this.deviceSessionService = deviceSessionService;
        this.registry = registry;
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent event) {
        String sessionId = event.getSession().getId();
        try {
            deviceSessionService.deselect(sessionId);
        } catch (Exception e) {
            LOG.warn("sessionDestroyed 清理设备上下文失败: session={}, reason={}", sessionId, e.getMessage());
        } finally {
            registry.removeSession(sessionId);
        }
    }
}
