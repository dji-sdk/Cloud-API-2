/**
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

/**
 * 航线执行「不可重建」原因展示（HYAPP-220269）。
 *
 * 原因码由后端 WaylineExecutionInfo.unavailableReason 给出，需与后端
 * MediaFolderResolver.REASON_* 常量逐字一致。
 */

/** 不可重建原因的展示文案 */
export interface UnavailableDisplay {
  /** 执行项右侧的短标签 */
  label: string
  /** 鼠标悬停提示，说明具体原因与排查方向 */
  tip: string
}

/** 未关联到照片 */
const REASON_NO_PHOTO = 'NO_PHOTO'

/** 有照片但路径无法识别为文件夹 */
const REASON_PATH_UNRECOGNIZED = 'PATH_UNRECOGNIZED'

/** 媒体查询失败 */
export const REASON_QUERY_FAILED = 'QUERY_FAILED'

const DISPLAY_BY_REASON: Record<string, UnavailableDisplay> = {
  [REASON_NO_PHOTO]: {
    label: '无媒体',
    tip: '该执行未关联到照片，可能尚未上传完成或本次飞行未拍照，无法重建',
  },
  [REASON_PATH_UNRECOGNIZED]: {
    label: '路径无法识别',
    tip: '该执行有照片，但照片所在的媒体文件夹路径无法识别，无法重建，请联系管理员查看后端日志',
  },
  [REASON_QUERY_FAILED]: {
    label: '查询失败',
    tip: '查询该执行的媒体文件失败，请稍后收起再展开航线重试',
  },
}

/** 后端未给出原因（旧版本后端 / mock 数据）时的兜底文案 */
const DEFAULT_DISPLAY: UnavailableDisplay = {
  label: '无媒体',
  tip: '该执行无可用媒体文件夹，无法重建',
}

/**
 * 把后端原因码转换为展示文案；未知或缺省原因码使用兜底文案。
 *
 * @param reason 后端返回的不可重建原因码
 * @returns 短标签与悬停提示
 */
export function describeUnavailable(reason?: string | null): UnavailableDisplay {
  if (!reason) return DEFAULT_DISPLAY
  return DISPLAY_BY_REASON[reason] ?? DEFAULT_DISPLAY
}
