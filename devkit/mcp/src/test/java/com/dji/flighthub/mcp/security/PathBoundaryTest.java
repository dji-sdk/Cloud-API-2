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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * PathBoundary 单元测试。
 */
class PathBoundaryTest {

    @TempDir
    Path tempDir;

    @Test
    void resolveWithinAllowedDir_shouldReturnPath_whenInsideAllowedDir() throws Exception {
        Path allowed = Files.createDirectory(tempDir.resolve("allowed"));
        Path file = Files.createFile(allowed.resolve("route.kmz"));

        assertEquals(file.toRealPath(), PathBoundary.resolveWithinAllowedDir(file.toString(), allowed));
    }

    @Test
    void resolveWithinAllowedDir_shouldReturnNull_whenOutsideAllowedDir() throws Exception {
        Path allowed = Files.createDirectory(tempDir.resolve("allowed"));
        Path outside = Files.createFile(tempDir.resolve("secret.txt"));

        assertNull(PathBoundary.resolveWithinAllowedDir(outside.toString(), allowed));
    }

    @Test
    void resolveWithinAllowedDir_shouldReturnNull_whenTraversalEscapes() throws Exception {
        Path allowed = Files.createDirectory(tempDir.resolve("allowed"));
        String traversal = allowed.resolve("../secret.txt").toString();

        assertNull(PathBoundary.resolveWithinAllowedDir(traversal, allowed));
    }

    @Test
    void resolveWithinAllowedDir_shouldReturnNull_whenSymlinkEscapes() throws Exception {
        Path allowed = Files.createDirectory(tempDir.resolve("allowed"));
        Path outside = Files.createFile(tempDir.resolve("secret.txt"));
        Path link = allowed.resolve("link.txt");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (UnsupportedOperationException | SecurityException e) {
            // 平台不支持符号链接时跳过
            return;
        }

        assertNull(PathBoundary.resolveWithinAllowedDir(link.toString(), allowed));
    }
}
