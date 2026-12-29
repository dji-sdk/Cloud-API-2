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

package com.dji.fh.feature.wayline.spi.sdk;

/**
 * 飞行任务媒体文件夹解析结果。
 *
 * <p>可用时 {@code folderId} 非空、{@code unavailableReason} 为 null；
 * 不可用时 {@code folderId} 为 null，{@code unavailableReason} 给出原因码
 * （见 {@link MediaFolderResolver} 的 {@code REASON_*} 常量），供前端展示具体原因。
 *
 * @param folderId          媒体文件夹 id（重建提交用）；不可用时为 null
 * @param photoCount        照片数（不可用时为已扫描到的照片数，可能为 0）
 * @param unavailableReason 不可用原因码；可用时为 null
 * @author DJI DevKit Team
 */
record MediaFolderResult(Integer folderId, int photoCount, String unavailableReason) {

    /**
     * 构造可用结果。
     *
     * @param folderId   媒体文件夹 id
     * @param photoCount 照片数
     * @return 可用结果
     */
    static MediaFolderResult available(int folderId, int photoCount) {
        return new MediaFolderResult(folderId, photoCount, null);
    }

    /**
     * 构造不可用结果。
     *
     * @param reason     不可用原因码
     * @param photoCount 已扫描到的照片数
     * @return 不可用结果
     */
    static MediaFolderResult unavailable(String reason, int photoCount) {
        return new MediaFolderResult(null, photoCount, reason);
    }

    /**
     * 是否可用于重建（存在文件夹 id）。
     *
     * @return 可用返回 true
     */
    boolean isAvailable() {
        return folderId != null;
    }

    /**
     * 在两个不可用结果中选出对用户更有排查价值的一个。
     *
     * <p>「有照片但路径无法识别」比「没有照片」更具体，优先返回；其余情况返回第一个。
     *
     * @param first  第一个结果
     * @param second 第二个结果
     * @return 信息量更大的结果
     */
    static MediaFolderResult moreInformative(MediaFolderResult first, MediaFolderResult second) {
        if (MediaFolderResolver.REASON_NO_PHOTO.equals(first.unavailableReason())
                && !MediaFolderResolver.REASON_NO_PHOTO.equals(second.unavailableReason())) {
            return second;
        }
        return first;
    }
}
