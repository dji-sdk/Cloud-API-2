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
 * 当前数据源不支持的飞行区域操作（如 SDK 模式下修改启用状态），控制器映射为 HTTP 400。
 *
 * @author DJI DevKit Team
 */
public class FlightAreaOperationNotSupportedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * 构造异常。
     *
     * @param message 面向用户的中文原因
     */
    public FlightAreaOperationNotSupportedException(String message) {
        super(message);
    }
}
