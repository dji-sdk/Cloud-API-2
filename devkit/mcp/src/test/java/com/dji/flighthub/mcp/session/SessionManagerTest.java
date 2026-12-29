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

package com.dji.flighthub.mcp.session;

import com.dji.flighthub.mcp.config.FlightHubProperties;
import com.dji.flighthub.mcp.context.RequestContext;
import com.dji.flighthub.mcp.sdk.SdkService;
import com.dji.flighthub.mcp.transport.ClientRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * SessionManager 单元测试。
 */
class SessionManagerTest {

    private static final String SERVER_ADDRESS = "https://example.com";
    private static final int SERVER_PORT = 443;
    private static final String ACCESS_TOKEN = "test-token";
    private static final String WORKSPACE_UUID = "ws-uuid-123";
    private static final String HTTP_AUTH_KEY = "user_id";
    private static final String HTTP_AUTH_VALUE = "test-user";
    private static final String WS_URL =
            "wss://example.com:443/openapi/v0.9/notification/ws/v1/notifications";

    private SessionManager sessionManager;
    private SdkService sdkService;

    @BeforeEach
    void setUp() {
        FlightHubProperties properties = new FlightHubProperties();
        properties.getSecurity().setMaxLevel(3);
        properties.getSecurity().setSessionTimeout(1800);
        properties.getServer().setAddress(SERVER_ADDRESS);
        properties.getServer().setPort(SERVER_PORT);
        properties.getAuth().setAccessToken(ACCESS_TOKEN);
        properties.getAuth().setWorkspaceUuid(WORKSPACE_UUID);
        properties.getAuth().setHttpAuthKey(HTTP_AUTH_KEY);
        properties.getAuth().setHttpAuthValue(HTTP_AUTH_VALUE);
        sessionManager = new SessionManager(properties);
        sdkService = mock(SdkService.class);
        sessionManager.setSdkService(sdkService);
    }

    @Test
    void getOrAutoConnect_shouldPassConfiguredAuthAndCreateSession_whenInitializeSucceeds() {
        when(sdkService.initialize(SERVER_ADDRESS, SERVER_PORT, ACCESS_TOKEN,
                WORKSPACE_UUID, WS_URL, HTTP_AUTH_KEY, HTTP_AUTH_VALUE)).thenReturn(1L);

        SessionContext session = sessionManager.getOrAutoConnect();

        assertNotNull(session);
        assertEquals(WORKSPACE_UUID, session.getWorkspaceUuid());
        assertSame(session, sessionManager.getActiveSession());
        verify(sdkService).initialize(SERVER_ADDRESS, SERVER_PORT, ACCESS_TOKEN,
                WORKSPACE_UUID, WS_URL, HTTP_AUTH_KEY, HTTP_AUTH_VALUE);
    }

    @Test
    void getOrAutoConnect_shouldNotCreateSession_whenInitializeFails() {
        when(sdkService.initialize(SERVER_ADDRESS, SERVER_PORT, ACCESS_TOKEN,
                WORKSPACE_UUID, WS_URL, HTTP_AUTH_KEY, HTTP_AUTH_VALUE)).thenReturn(-1L);

        assertNull(sessionManager.getOrAutoConnect());
        assertFalse(sessionManager.hasActiveSession());
        assertNull(sessionManager.getActiveSession());
        verify(sdkService).initialize(SERVER_ADDRESS, SERVER_PORT, ACCESS_TOKEN,
                WORKSPACE_UUID, WS_URL, HTTP_AUTH_KEY, HTTP_AUTH_VALUE);
    }

    @Test
    void getOrAutoConnect_shouldRetryAndCreateSession_whenInitializeSucceedsAfterFailure() {
        when(sdkService.initialize(SERVER_ADDRESS, SERVER_PORT, ACCESS_TOKEN,
                WORKSPACE_UUID, WS_URL, HTTP_AUTH_KEY, HTTP_AUTH_VALUE)).thenReturn(-1L, 1L);

        assertNull(sessionManager.getOrAutoConnect());
        assertFalse(sessionManager.hasActiveSession());

        SessionContext session = sessionManager.getOrAutoConnect();

        assertNotNull(session);
        assertSame(session, sessionManager.getActiveSession());
        verify(sdkService, times(2)).initialize(SERVER_ADDRESS, SERVER_PORT, ACCESS_TOKEN,
                WORKSPACE_UUID, WS_URL, HTTP_AUTH_KEY, HTTP_AUTH_VALUE);
    }

    @Test
    void getOrAutoConnect_shouldNotInitialize_whenSessionExists() {
        SessionContext existing = sessionManager.createSession(WORKSPACE_UUID, "TestWorkspace");

        assertSame(existing, sessionManager.getOrAutoConnect());
        verifyNoInteractions(sdkService);
    }

    @Test
    void createSession_shouldReturnValidSession() {
        SessionContext session = sessionManager.createSession("ws-uuid-123", "TestWorkspace");

        assertNotNull(session);
        assertTrue(session.getSessionId().startsWith("sess_"));
        assertEquals(12, session.getSessionId().replace("sess_", "").length());
        assertEquals("ws-uuid-123", session.getWorkspaceUuid());
        assertEquals("TestWorkspace", session.getWorkspaceName());
        assertEquals(3, session.getMaxSecurityLevel());
    }

    @Test
    void getActiveSession_shouldReturnNullWhenEmpty() {
        assertNull(sessionManager.getActiveSession());
    }

    @Test
    void getActiveSession_shouldReturnSessionAfterCreate() {
        SessionContext created = sessionManager.createSession("uuid", "name");
        SessionContext active = sessionManager.getActiveSession();

        assertNotNull(active);
        assertEquals(created.getSessionId(), active.getSessionId());
    }

    @Test
    void hasActiveSession_shouldReflectState() {
        assertFalse(sessionManager.hasActiveSession());
        sessionManager.createSession("uuid", "name");
        assertTrue(sessionManager.hasActiveSession());
    }

    @Test
    void closeSession_shouldRemoveSession() {
        SessionContext session = sessionManager.createSession("uuid", "name");
        sessionManager.closeSession(session.getSessionId());

        assertFalse(sessionManager.hasActiveSession());
        assertNull(sessionManager.getActiveSession());
    }

    @Test
    void closeSession_shouldBeIdempotent() {
        SessionContext session = sessionManager.createSession("uuid", "name");
        sessionManager.closeSession(session.getSessionId());
        // 第二次调用不应抛异常
        sessionManager.closeSession(session.getSessionId());
        assertFalse(sessionManager.hasActiveSession());
    }

    @Test
    void closeAllSessions_shouldClearAll() {
        sessionManager.createSession("uuid1", "name1");
        sessionManager.createSession("uuid2", "name2");
        sessionManager.closeAllSessions();

        assertFalse(sessionManager.hasActiveSession());
    }

    @Test
    void getSession_shouldReturnByIdOrNull() {
        SessionContext session = sessionManager.createSession("uuid", "name");

        assertNotNull(sessionManager.getSession(session.getSessionId()));
        assertNull(sessionManager.getSession("non-existent-id"));
    }

    // ==================== stdio 模式 clientId 路由（回归防护） ====================

    /**
     * 验证 stdio 模式下 ClientRegistry 已注入但无 "stdio" entry 时，
     * getActiveSession 仍应回退返回首个 session，而非误返回 null。
     *
     * <p>回归场景：StdioTransport 设置 RequestContext.clientId="stdio"，
     * ClientRegistry 作为 @Component 在 stdio profile 下也会被注入（非 null），
     * 若不识别 STDIO_CLIENT_ID 会走进 SSE 路由分支并返回 null，
     * 导致本地 IDE 集成 connect 后所有工具调用失败。
     */
    @Test
    void getActiveSession_shouldReturnFirstSession_whenStdioClientWithRegistryInjected() {
        // 模拟 Spring 在 stdio profile 下注入 ClientRegistry（bean 存在但无 stdio entry）
        ClientRegistry registry = new ClientRegistry();
        sessionManager.setClientRegistry(registry);

        SessionContext created = sessionManager.createSession("uuid", "name");

        // 模拟 StdioTransport 设置的请求上下文
        RequestContext.set("req-1", "fh_device_list", RequestContext.STDIO_CLIENT_ID);
        try {
            SessionContext active = sessionManager.getActiveSession();
            assertNotNull(active, "stdio 模式下应回退返回首个 session，而非 null");
            assertEquals(created.getSessionId(), active.getSessionId());
        } finally {
            RequestContext.clear();
        }
    }

    /**
     * 验证 SSE 模式下客户端未绑定 session 时返回 null（不回退到首个 session）。
     */
    @Test
    void getActiveSession_shouldReturnNull_whenSseClientNotBound() {
        ClientRegistry registry = new ClientRegistry();
        sessionManager.setClientRegistry(registry);
        sessionManager.createSession("uuid", "name");

        // SSE 客户端已注册但未 bindSession
        registry.register("sse-client-1", null);

        RequestContext.set("req-2", "fh_takeoff", "sse-client-1");
        try {
            assertNull(sessionManager.getActiveSession(),
                    "SSE 客户端未绑定 session 时应返回 null，不应回退到首个 session");
        } finally {
            RequestContext.clear();
        }
    }

    /**
     * 验证 SSE 模式下客户端已绑定 session 时精确路由返回绑定的 session。
     */
    @Test
    void getActiveSession_shouldReturnBoundSession_whenSseClientBound() {
        ClientRegistry registry = new ClientRegistry();
        sessionManager.setClientRegistry(registry);

        SessionContext first = sessionManager.createSession("uuid-1", "name-1");
        SessionContext second = sessionManager.createSession("uuid-2", "name-2");

        registry.register("sse-client-2", null);
        registry.bindSession("sse-client-2", second.getSessionId());

        RequestContext.set("req-3", "fh_takeoff", "sse-client-2");
        try {
            SessionContext active = sessionManager.getActiveSession();
            assertNotNull(active);
            assertEquals(second.getSessionId(), active.getSessionId(),
                    "SSE 模式应精确路由到客户端绑定的 session，而非首个");
            assertNotEquals(first.getSessionId(), active.getSessionId());
        } finally {
            RequestContext.clear();
        }
    }

    @Test
    void closeSession_shouldInvokeCancelActions_whenListensRegistered() {
        SessionContext session = sessionManager.createSession("ws-uuid", "TestWS");
        java.util.concurrent.atomic.AtomicBoolean cancelled1 = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicBoolean cancelled2 = new java.util.concurrent.atomic.AtomicBoolean(false);

        session.registerListen("ai::D1::ai_data", "ai_data:DRONE-001", () -> cancelled1.set(true));
        session.registerListen("ai::D1::alarm_state", "alarm:DRONE-001", () -> cancelled2.set(true));

        sessionManager.closeSession(session.getSessionId());

        assertTrue(cancelled1.get(), "cancel action for first listen should have been called");
        assertTrue(cancelled2.get(), "cancel action for second listen should have been called");
    }

    @Test
    void closeSession_shouldContinue_whenOneCancelActionThrows() {
        SessionContext session = sessionManager.createSession("ws-uuid", "TestWS");
        java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean(false);
        session.registerListen("bad", "bad", () -> {
            throw new IllegalStateException("boom");
        });
        session.registerListen("good", "good", () -> cancelled.set(true));

        sessionManager.closeSession(session.getSessionId());

        assertTrue(cancelled.get(), "a failing cancel action must not block the others");
    }

    @Test
    void registerListen_shouldBeVisibleInRegistryAndCount() {
        SessionContext session = sessionManager.createSession("ws-uuid", "TestWS");
        session.registerListen("k1", "ai_data:D1", () -> {});
        session.addListenId(7);

        assertEquals(1, session.getListenRegistry().size());
        assertEquals(2, session.getActiveListenCount());
    }

    @Test
    void registerListen_shouldKeepBothEntries_whenDifferentKeysShareSameSdkId() {
        SessionContext session = sessionManager.createSession("ws-uuid", "TestWS");
        java.util.concurrent.atomic.AtomicInteger cancelCount = new java.util.concurrent.atomic.AtomicInteger();
        session.registerListen("ai::D1::ai_data", "a", cancelCount::incrementAndGet);
        session.registerListen("sei::D1::ai_sei:81-0-0", "b", cancelCount::incrementAndGet);

        assertEquals(2, session.getListenRegistry().size());
        session.cancelListen("ai::D1::ai_data");
        assertEquals(1, cancelCount.get());
        assertEquals(1, session.getListenRegistry().size());
    }

    @Test
    void cancelListen_shouldRunCancelActionAndRemoveRegistration() {
        SessionContext session = sessionManager.createSession("ws-uuid", "TestWS");
        java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean(false);
        session.registerListen("k", "test:D1", () -> cancelled.set(true));

        assertTrue(session.cancelListen("k"));

        assertTrue(cancelled.get(), "cancel action must run");
        assertTrue(session.getListenRegistry().isEmpty());
    }

    @Test
    void cancelListen_shouldReturnFalse_whenKeyNotRegistered() {
        SessionContext session = sessionManager.createSession("ws-uuid", "TestWS");
        assertFalse(session.cancelListen("missing"));
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }
}
