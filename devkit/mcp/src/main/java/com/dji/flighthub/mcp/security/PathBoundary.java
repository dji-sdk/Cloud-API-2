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

package com.dji.flighthub.mcp.security;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 本地文件上传路径边界校验工具。
 *
 * <p>统一约束调用方可控的文件路径必须位于服务端配置的允许目录内，
 * 防止路径穿越（{@code ../../etc/passwd}）与符号链接逃逸。
 *
 * @author DJI FlightHub SDK Team
 */
public final class PathBoundary {

    private PathBoundary() {
    }

    /**
     * 将上传路径解析为允许目录内的绝对真实路径。
     *
     * <p>优先用 {@link Path#toRealPath()} 解析符号链接；若文件尚不存在（如 mock 模式下
     * 仅校验路径合法性），回退到词法归一并校验边界。两者都不在允许目录内则返回 null。
     *
     * @param filePath   原始文件路径
     * @param allowedDir 允许上传的目录（已归一化的绝对路径）
     * @return 允许目录内的解析路径，越界则返回 null
     */
    public static Path resolveWithinAllowedDir(String filePath, Path allowedDir) {
        Path resolved;
        try {
            resolved = Paths.get(filePath).toRealPath();
        } catch (IOException e) {
            // 文件不存在或不可访问：回退到词法归一，真实读取错误交给后续 SDK 调用返回。
            resolved = Paths.get(filePath).normalize().toAbsolutePath();
        }
        if (resolved.startsWith(allowedDir)) {
            return resolved;
        }
        // macOS 下 /tmp 等路径是指向 /private 前缀的符号链接，允许目录本身也按真实路径再比一次
        try {
            Path realAllowedDir = allowedDir.toRealPath();
            if (!realAllowedDir.equals(allowedDir) && resolved.startsWith(realAllowedDir)) {
                return resolved;
            }
        } catch (IOException ignored) {
            // 允许目录不存在时只按归一化路径判断
        }
        return null;
    }
}
