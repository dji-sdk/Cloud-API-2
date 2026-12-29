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

package com.dji.fh.feature.flightarea.service;

/**
 * 底座（上游）调用异常：调用失败映射 HTTP 502，SDK 未就绪映射 HTTP 503。
 *
 * @author DJI DevKit Team
 */
public class FlightAreaUpstreamException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** 是否为「底座不可用」（SDK 未初始化等），区别于一次调用失败 */
    private final boolean unavailable;

    private FlightAreaUpstreamException(String message, boolean unavailable, Throwable cause) {
        super(message, cause);
        this.unavailable = unavailable;
    }

    /**
     * 底座调用失败（业务错误或超时）。
     *
     * @param message 中文原因
     * @param cause   原始异常，可为 null
     * @return 异常实例
     */
    public static FlightAreaUpstreamException failed(String message, Throwable cause) {
        return new FlightAreaUpstreamException(message, false, cause);
    }

    /**
     * 底座不可用（SDK 未初始化或模块缺失）。
     *
     * @param message 中文原因
     * @param cause   原始异常，可为 null
     * @return 异常实例
     */
    public static FlightAreaUpstreamException unavailable(String message, Throwable cause) {
        return new FlightAreaUpstreamException(message, true, cause);
    }

    /**
     * 是否为底座不可用。
     *
     * @return 不可用返回 true
     */
    public boolean isUnavailable() {
        return unavailable;
    }
}
