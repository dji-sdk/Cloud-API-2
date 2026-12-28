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

import type { FH2ConfigResult } from './useFH2Config'
import { buildSdkAuth } from '@/utils/sdkAuth'
import type { WaylineEditorOptions } from '@/types/fh2'

/** 编辑器初始语言 */
const EDITOR_LANGUAGE = 'zh'

/** OSS 上传对象 key 前缀 */
const OSS_OBJECT_KEY_PREFIX = 'skeleton_wayline'

/**
 * 构建 WaylineEditor 构造参数。
 *
 * <p>从 SFC 抽出为纯函数，便于单元测试并隔离 SDK 集成细节。
 *
 * @param cfg      FH2 运行时配置
 * @param messages i18n 文案字典（paas.js 注入的 window.URANUS_LANGUAGE）
 * @return WaylineEditor 构造参数
 */
export function buildWaylineEditorOptions(
  cfg: FH2ConfigResult,
  messages: unknown,
): WaylineEditorOptions {
  const auth = buildSdkAuth(cfg.sdkAuthKey, cfg.sdkAuthValue)
  return {
    hostUrl: cfg.address,
    api: {
      baseUrl: `${cfg.baseUrl}/gateway`,
      auth,
    },
    ws: { url: cfg.wssUrl, auth },
    // 关键：WASM 运行时依赖（PPE/WPMZ 等）资源 base。
    // 不传则默认从 wayline-edit-sdk 自身目录加载，FH2 服务器该目录缺失会 load failed。
    runtimeDepsBasePath: `${cfg.address}/paasjs-demo/sdk-runtime`,
    map: {
      mode: 'internal',
      env: {
        cesiumBaseUrl: `${cfg.address}/paasjs-demo/sdk-runtime/cesium/`,
        terrainKey: '',
        featureGateway: [],
      },
    },
    oss: { objectKeyPrefix: OSS_OBJECT_KEY_PREFIX },
    features: { thirdPartyAlgo: true },
    // 关键：必须透传 paas.js 注入的 window.URANUS_LANGUAGE 文案字典。
    // 缺失时 SDK i18n 无法解析 lens 等 key，左侧面板「作业镜头」等字段会原样
    // 显示递归 i18n key 路径（如 wayline.camera.wayline.camera_zoom），并因串
    // 过长而溢出容器（HYAPP-203333）。
    locale: { language: EDITOR_LANGUAGE, messages },
  }
}