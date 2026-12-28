// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo.service;

import jakarta.servlet.http.HttpSessionEvent;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class FovDemoSessionListenerTest {

    private final DeviceSessionService deviceSessionService = mock(DeviceSessionService.class);
    private final SessionRegistry registry = mock(SessionRegistry.class);
    private final FovDemoSessionListener listener =
            new FovDemoSessionListener(deviceSessionService, registry);

    @Test
    void sessionDestroyed_shouldDeselectAndRemoveSession() {
        MockHttpSession session = new MockHttpSession();

        listener.sessionDestroyed(new HttpSessionEvent(session));

        verify(deviceSessionService).deselect(session.getId());
        verify(registry).removeSession(session.getId());
    }

    @Test
    void sessionDestroyed_shouldStillRemoveSession_whenDeselectFails() {
        MockHttpSession session = new MockHttpSession();
        doThrow(new IllegalStateException("deselect failed"))
                .when(deviceSessionService).deselect(session.getId());

        listener.sessionDestroyed(new HttpSessionEvent(session));

        verify(registry).removeSession(session.getId());
    }
}
