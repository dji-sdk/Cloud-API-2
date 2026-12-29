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

package com.dji.flighthub.mcp.sdk;

import com.dji.flighthub.mcp.config.FlightHubProperties;
import com.dji.flighthubsdk.FlightHubCallback;
import com.dji.flighthubsdk.FlightHubSDK;
import com.dji.flighthubsdk.bean.FlightHubError;
import com.dji.flighthubsdk.bean.FlightHubSdkConfig;
import com.dji.flighthubsdk.core.DeviceManageModule;
import com.dji.flighthubsdk.core.Workspace;
import com.dji.flighthubsdk.generated.FlightHubSdk;
import com.dji.flighthubsdk.generated.FlightHubSdkErrorCode;
import com.dji.flighthubsdk.generated.IWorkspace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.mockito.MockedConstruction;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/**
 * SDK 连接验证与失败清理的回归测试，不依赖 JNI 或真实网关。
 *
 * @author DJI DevKit Team
 */
class SdkServiceTest {

    private static final String ADDRESS = "http://gateway.example.com";
    private static final int PORT = 30812;
    private static final String AUTH_KEY = "user_id";
    private static final String AUTH_VALUE = "registered-user";

    private SdkService service;
    private DeviceManageModule devices;
    private MockedStatic<FlightHubSDK> sdk;
    private MockedStatic<FlightHubSdk> nativeSdk;
    private MockedConstruction<Workspace> workspaces;

    @BeforeEach
    void setUp() {
        FlightHubProperties properties = new FlightHubProperties();
        properties.getServer().setAddress(ADDRESS);
        service = new SdkService(properties) {
            @Override
            public boolean isMockMode() {
                return false;
            }
        };
        devices = mock(DeviceManageModule.class);
        workspaces = mockConstruction(Workspace.class,
                (mock, context) -> when(mock.getDeviceManageModule()).thenReturn(devices));
        respondWith(new FlightHubError(FlightHubSdkErrorCode.SUCCESS));
        sdk = mockStatic(FlightHubSDK.class);
        nativeSdk = mockStatic(FlightHubSdk.class);
        sdk.when(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)))
                .thenReturn(FlightHubSdkErrorCode.SUCCESS);
        sdk.when(() -> FlightHubSDK.setHttpHeaders(anyList())).thenReturn(FlightHubSdkErrorCode.SUCCESS);
        sdk.when(() -> FlightHubSDK.setWebSocketAuthHeaders(anyList())).thenReturn(FlightHubSdkErrorCode.SUCCESS);
        sdk.when(FlightHubSDK::getVersion).thenReturn("2.test");
        sdk.when(FlightHubSDK::shutdown).thenReturn(FlightHubSdkErrorCode.SUCCESS);
        nativeSdk.when(FlightHubSdk::getWorkspaceInstance).thenReturn(mock(IWorkspace.class));
    }

    @AfterEach
    void tearDown() {
        workspaces.close();
        nativeSdk.close();
        sdk.close();
    }

    @Test
    void initialize_shouldVerifyWorkspace_whenDeviceListEmpty() {
        assertEquals(1L, connect());
        assertTrue(service.isInitialized());
        assertSame(workspaces.constructed().get(0), service.getWorkspace());
        verify(devices).getDeviceList(any(FlightHubCallback.DeviceListCallback.class));
        sdk.verify(FlightHubSDK::shutdown, never());
    }

    @ParameterizedTest
    @CsvSource(value = {"user_id,NULL", "user_id,' '", "NULL,registered-user", "user_id,your-auth-value"},
            nullValues = "NULL")
    void initialize_shouldRejectInvalidGatewayAuth_beforeNativeInit(String key, String value) {
        assertEquals(-1L, service.initialize(ADDRESS, PORT, null, null, null, key, value));
        assertDisconnected();
        sdk.verify(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)), never());
        sdk.verify(FlightHubSDK::shutdown, never());
    }

    @Test
    void initialize_shouldAllowOtherAuthModes_whenGatewayAuthAbsent() {
        assertEquals(1L, service.initialize(ADDRESS, PORT, "access-token", null, null, null, null));
        verify(devices).getDeviceList(any(FlightHubCallback.DeviceListCallback.class));
    }

    @Test
    void initialize_shouldNotShutdownAndPermitRetry_whenGatewayRejectsRequest() {
        respondWith(new FlightHubError(FlightHubSdkErrorCode.ERROR_OPERATION_FAILED, 401, 1001, "Unauthorized"));

        assertEquals(-1L, connect());
        assertFalse(service.isInitialized());
        // 401 后 shutdown 会触发 3.3.7 Linux 原生库 SIGSEGV，必须保留已初始化的 SDK 实例
        sdk.verify(FlightHubSDK::shutdown, never());

        respondWith(new FlightHubError(FlightHubSdkErrorCode.SUCCESS));
        assertEquals(1L, connect());
        sdk.verify(FlightHubSDK::shutdown, never());
        // 复用已初始化的原生 SDK：不重复 initialize，也不重建 Workspace
        sdk.verify(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)), times(1));
        assertEquals(1, workspaces.constructed().size());
        assertSame(workspaces.constructed().get(0), service.getWorkspace());
    }

    @Test
    void initialize_shouldCleanUp_whenWorkspaceMissing() {
        nativeSdk.when(FlightHubSdk::getWorkspaceInstance).thenReturn(null);

        assertEquals(-1L, connect());
        assertDisconnected();
        sdk.verify(FlightHubSDK::shutdown);
    }

    @ParameterizedTest
    @CsvSource({"http", "websocket"})
    void initialize_shouldCleanUp_whenSettingAuthHeadersFails(String channel) {
        if ("http".equals(channel)) {
            sdk.when(() -> FlightHubSDK.setHttpHeaders(anyList()))
                    .thenReturn(FlightHubSdkErrorCode.ERROR_OPERATION_FAILED);
        } else {
            sdk.when(() -> FlightHubSDK.setWebSocketAuthHeaders(anyList()))
                    .thenReturn(FlightHubSdkErrorCode.ERROR_OPERATION_FAILED);
        }

        assertEquals(-1L, connect());
        assertDisconnected();
        sdk.verify(FlightHubSDK::shutdown);
        verifyNoInteractions(devices);
    }

    @Test
    void initialize_shouldClearState_whenCleanupThrows() {
        sdk.when(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)))
                .thenReturn(FlightHubSdkErrorCode.ERROR_OPERATION_FAILED);
        sdk.when(FlightHubSDK::shutdown).thenThrow(new IllegalStateException("shutdown failed"));

        assertEquals(-1L, connect());
        assertDisconnected();
    }

    @Test
    void initialize_shouldBlockRetryUntilCleanupSucceeds_whenShutdownReturnsError() {
        sdk.when(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)))
                .thenReturn(FlightHubSdkErrorCode.ERROR_OPERATION_FAILED);
        sdk.when(FlightHubSDK::shutdown).thenReturn(FlightHubSdkErrorCode.ERROR_OPERATION_FAILED);

        assertEquals(-1L, connect());
        assertDisconnected();
        sdk.when(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)))
                .thenReturn(FlightHubSdkErrorCode.SUCCESS);
        assertEquals(-1L, connect());
        sdk.verify(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)), times(1));

        sdk.when(FlightHubSDK::shutdown).thenReturn(FlightHubSdkErrorCode.SUCCESS);
        assertEquals(1L, connect());
        sdk.verify(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)), times(2));
    }

    @Test
    void initialize_shouldPermitRetry_whenFailedSdkWasNotInitialized() {
        sdk.when(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)))
                .thenReturn(FlightHubSdkErrorCode.ERROR_INIT_FAILED);
        sdk.when(FlightHubSDK::shutdown).thenReturn(FlightHubSdkErrorCode.ERROR_NOT_INITIALIZED);

        assertEquals(-1L, connect());
        assertDisconnected();
        sdk.when(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)))
                .thenReturn(FlightHubSdkErrorCode.SUCCESS);

        assertEquals(1L, connect());
    }

    @Test
    void initialize_shouldPreserveSharedSdk_whenNewClientVerificationFails() {
        assertEquals(1L, connect());
        respondWith(new FlightHubError(FlightHubSdkErrorCode.ERROR_OPERATION_FAILED));

        assertEquals(-1L, connect());
        assertTrue(service.isInitialized());
        assertSame(workspaces.constructed().get(0), service.getWorkspace());
        sdk.verify(FlightHubSDK::shutdown, never());
    }

    @Test
    void initialize_shouldNotShutdown_whenBusinessProbeTimesOut() {
        doAnswer(invocation -> null).when(devices)
                .getDeviceList(any(FlightHubCallback.DeviceListCallback.class));
        try (MockedStatic<SdkCallbackBridge> bridge = mockStatic(SdkCallbackBridge.class)) {
            bridge.when(() -> SdkCallbackBridge.await(any()))
                    .thenThrow(new SdkCallbackBridge.SdkTimeoutException("timeout"));

            assertEquals(-1L, connect());
            assertFalse(service.isInitialized());
            // 验证超时同样保留 SDK 实例，避免 shutdown 触发原生崩溃
            sdk.verify(FlightHubSDK::shutdown, never());
        }
    }

    @Test
    void initialize_shouldNotShutdown_whenBusinessErrorMissing() {
        respondWith(null);

        assertEquals(-1L, connect());
        assertFalse(service.isInitialized());
        sdk.verify(FlightHubSDK::shutdown, never());
    }

    @Test
    void initialize_shouldReadGatewayAuth_whenUsingFiveArgumentOverload() {
        FlightHubProperties properties = new FlightHubProperties();
        properties.getServer().setAddress(ADDRESS);
        properties.getAuth().setHttpAuthKey(AUTH_KEY);
        // 未完整配置时，旧重载也不得绕过统一校验。
        SdkService configured = new SdkService(properties) {
            @Override
            public boolean isMockMode() {
                return false;
            }
        };

        assertEquals(-1L, configured.initialize(ADDRESS, PORT, null, null, null));
        sdk.verify(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)), never());
    }

    @Test
    void initialize_shouldCleanUp_whenNativeInitFails() {
        sdk.when(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)))
                .thenReturn(FlightHubSdkErrorCode.ERROR_OPERATION_FAILED);

        assertEquals(-1L, connect());
        assertDisconnected();
        sdk.verify(FlightHubSDK::shutdown);
    }

    @Test
    void initialize_shouldVerifyWorkspace_whenNativeSdkAlreadyInitialized() {
        sdk.when(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)))
                .thenReturn(FlightHubSdkErrorCode.ERROR_ALREADY_INITIALIZED);

        assertEquals(1L, connect());
        verify(devices).getDeviceList(any(FlightHubCallback.DeviceListCallback.class));
    }

    @Test
    void shutdown_shouldClearStateAndBeIdempotent_whenConnected() {
        assertEquals(1L, connect());

        service.shutdown();
        service.shutdown();

        assertDisconnected();
        sdk.verify(FlightHubSDK::shutdown);
    }

    @Test
    void initialize_shouldRejectTargetOutsideServerConfig() {
        FlightHubProperties properties = new FlightHubProperties();
        properties.getServer().setAddress("http://configured.example.com");
        SdkService configured = new SdkService(properties) {
            @Override
            public boolean isMockMode() {
                return false;
            }
        };

        assertEquals(-1L, configured.initialize("http://attacker.example.com", PORT,
                null, null, null, AUTH_KEY, AUTH_VALUE));
        assertFalse(configured.isInitialized());
        sdk.verify(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)), never());
    }

    @Test
    void initializeTrustedLocalTarget_shouldAllowUserProvidedTarget_whenLocalStdio() {
        FlightHubProperties properties = new FlightHubProperties();
        properties.getServer().setAddress("http://localhost");
        SdkService configured = new SdkService(properties) {
            @Override
            public boolean isMockMode() {
                return false;
            }
        };

        assertEquals(1L, configured.initializeTrustedLocalTarget("http://192.168.1.100", PORT,
                null, null, null, AUTH_KEY, AUTH_VALUE));
        assertTrue(configured.isInitialized());
        sdk.verify(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)));
    }

    @Test
    void initializeTrustedLocalTarget_shouldRejectNotificationHostDifferentFromServer() {
        FlightHubProperties properties = new FlightHubProperties();
        properties.getServer().setAddress("http://localhost");
        SdkService configured = new SdkService(properties) {
            @Override
            public boolean isMockMode() {
                return false;
            }
        };

        assertEquals(-1L, configured.initializeTrustedLocalTarget("http://192.168.1.100", PORT, null, null,
                "ws://attacker.example.com:30812/openapi/v0.9/notification/ws/v1/notifications",
                AUTH_KEY, AUTH_VALUE));
        assertFalse(configured.isInitialized());
        sdk.verify(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)), never());
    }

    @Test
    void initialize_shouldRejectNotificationHostDifferentFromServer() {
        assertEquals(-1L, service.initialize(ADDRESS, PORT, null, null,
                "ws://attacker.example.com:30812/openapi/v0.9/notification/ws/v1/notifications",
                AUTH_KEY, AUTH_VALUE));
        assertFalse(service.isInitialized());
        sdk.verify(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)), never());
    }

    @Test
    void initialize_shouldSkipRealValidation_whenMockMode() {
        SdkService mockService = new SdkService() {
            @Override
            public boolean isMockMode() {
                return true;
            }
        };

        assertEquals(1L, mockService.initialize(ADDRESS, PORT, null, null, null, AUTH_KEY, null));
        assertEquals(1L, mockService.initialize(ADDRESS, PORT, null, null, null, AUTH_KEY, null));
        mockService.shutdown();

        assertFalse(mockService.isInitialized());
        sdk.verify(() -> FlightHubSDK.initialize(any(FlightHubSdkConfig.class)), never());
        sdk.verify(FlightHubSDK::shutdown, never());
        verifyNoInteractions(devices);
    }

    private long connect() {
        return service.initialize(ADDRESS, PORT, null, null, null, AUTH_KEY, AUTH_VALUE);
    }

    private void respondWith(FlightHubError error) {
        doAnswer(invocation -> {
            FlightHubCallback.DeviceListCallback callback = invocation.getArgument(0);
            callback.onResult(List.of(), error);
            return null;
        }).when(devices).getDeviceList(any(FlightHubCallback.DeviceListCallback.class));
    }

    private void assertDisconnected() {
        assertFalse(service.isInitialized());
        assertEquals(-1L, service.getSdkSessionId());
        assertNull(service.getWorkspace());
    }
}
