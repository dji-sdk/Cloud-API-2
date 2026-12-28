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

import com.dji.flighthubsdk.FlightHubSDK;
import com.dji.flighthubsdk.core.SafetyServiceModule;
import com.dji.flighthubsdk.core.Workspace;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * SDK 异步回调 → 同步桥接工具。
 *
 * <p>将 SDK 回调模式转为 {@link CompletableFuture}，统一超时和异常处理，
 * 以及底座 SDK 模块获取（{@link #requireSafetyModule()}）、时间戳归一化（{@link #normalizeToEpochSeconds(long)}）。
 * 各 feature 模块独立维护，不互相依赖。
 *
 * @author DJI DevKit Team
 */
final class SdkBridge {

    private static final long DEFAULT_TIMEOUT_SECONDS = 10;
    /** 时间戳大于该阈值视为毫秒级 */
    private static final long EPOCH_MILLIS_THRESHOLD = 1_000_000_000_000L;
    /** 毫秒转秒的除数 */
    private static final long MILLIS_PER_SECOND = 1000L;

    private SdkBridge() {
    }

    /**
     * 将时间戳统一归一化为秒级 epoch。
     *
     * <p>SDK 可能返回秒或毫秒级时间戳，通过阈值判断：大于 10^12 视为毫秒，除以 1000 转为秒。
     *
     * @param timestamp SDK 返回的时间戳（秒或毫秒）
     * @return 秒级 epoch
     */
    static long normalizeToEpochSeconds(long timestamp) {
        if (timestamp > EPOCH_MILLIS_THRESHOLD) {
            return timestamp / MILLIS_PER_SECOND;
        }
        return timestamp;
    }

    /**
     * 等待 future 完成，超时或异常时抛出 {@link SdkQueryException}。
     *
     * @param future SDK 回调填充的 future
     * @param <T>    结果类型
     * @return SDK 返回结果
     * @throws SdkQueryException 超时或 SDK 错误
     */
    static <T> T await(CompletableFuture<T> future) {
        try {
            return future.get(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new SdkQueryException("SDK 查询超时（" + DEFAULT_TIMEOUT_SECONDS + "s）");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            throw new SdkQueryException(
                    cause != null ? cause.getMessage() : "SDK 回调异常");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SdkQueryException("SDK 查询被中断");
        }
    }

    /**
     * 获取底座安全服务模块（离线地图、自定义飞行区域共用）。
     *
     * @return SafetyServiceModule
     * @throws IllegalStateException SDK 未初始化或模块不可用
     */
    static SafetyServiceModule requireSafetyModule() {
        Workspace ws = FlightHubSDK.getWorkspaceInstance();
        if (ws == null) {
            throw new IllegalStateException("Workspace 不可用，SDK 未初始化");
        }
        SafetyServiceModule ssm = ws.getSafetyServiceModule();
        if (ssm == null) {
            throw new IllegalStateException("SafetyServiceModule 不可用");
        }
        return ssm;
    }

    /**
     * SDK 查询异常（非受检）。
     */
    static class SdkQueryException extends RuntimeException {

        SdkQueryException(String message) {
            super(message);
        }
    }
}
