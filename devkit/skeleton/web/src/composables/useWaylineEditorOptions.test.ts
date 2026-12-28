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

import { describe, it, expect } from 'vitest'
import { buildWaylineEditorOptions } from './useWaylineEditorOptions'
import type { FH2ConfigResult } from './useFH2Config'

/** 测试用 FH2 配置替身 */
const cfg: FH2ConfigResult = {
  address: 'http://10.0.0.1',
  port: '30812',
  baseUrl: 'http://10.0.0.1:30812',
  wssUrl: 'ws://10.0.0.1:30812/openapi/v0.9/notification/ws/v1/notifications',
  prjId: 'prj-1',
  sdkAuthKey: '',
  sdkAuthValue: '',
}

describe('buildWaylineEditorOptions', () => {
  it('应将 messages 文案字典透传到 locale（修复 i18n key 原样显示 HYAPP-203333）', () => {
    const dict = { wayline: { camera_zoom: '变焦镜头' } }
    const opts = buildWaylineEditorOptions(cfg, dict)
    expect(opts.locale?.messages).toBe(dict)
    expect(opts.locale?.language).toBe('zh')
  })

  it('messages 为 undefined 时 locale 仍含 language', () => {
    const opts = buildWaylineEditorOptions(cfg, undefined)
    expect(opts.locale?.language).toBe('zh')
    expect(opts.locale?.messages).toBeUndefined()
  })

  it('api.baseUrl 应指向 /gateway 网关', () => {
    const opts = buildWaylineEditorOptions(cfg, {})
    expect(opts.api.baseUrl).toBe('http://10.0.0.1:30812/gateway')
  })

  it('map 应使用 internal 模式并指向 sdk-runtime 的 cesium 资源', () => {
    const opts = buildWaylineEditorOptions(cfg, {})
    expect(opts.map?.mode).toBe('internal')
    expect(opts.map?.env?.cesiumBaseUrl).toBe('http://10.0.0.1/paasjs-demo/sdk-runtime/cesium/')
  })

  it('附加鉴权头非空时应并入 authKeys', () => {
    const withAuth: FH2ConfigResult = { ...cfg, sdkAuthKey: 'user_id', sdkAuthValue: 'u-1' }
    const opts = buildWaylineEditorOptions(withAuth, {})
    expect(opts.api.auth.authKeys).toEqual(['X-User-Token', 'user_id'])
  })
})