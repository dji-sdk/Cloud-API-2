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

import { beforeEach, describe, expect, it } from 'vitest'
import { buildSdkAuth } from './sdkAuth'

/**
 * FH2 SDK 鉴权对象构造单测。
 *
 * 守住现场回归：直播大屏点设备时请求 FH2 网关 401 `rejected by webhook`。
 * 网关 isv-webhook-auth 按 auth_keys 声明读取凭据头，缺 user_id 即拒绝；
 * 此处锁定「authKeys 与 headers 必须同时包含附加鉴权头」，三者缺一不可。
 */
describe('buildSdkAuth', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  it('未配置附加鉴权头时只带 X-User-Token', () => {
    localStorage.setItem('x-user-token', 'skeleton-jwt')

    const auth = buildSdkAuth('', '')

    expect(auth.authKeys).toEqual(['X-User-Token'])
    expect(auth.headers()).toEqual({ 'X-User-Token': 'skeleton-jwt' })
  })

  it('配置附加鉴权头时应并入 authKeys 并随 headers 发送', () => {
    localStorage.setItem('x-user-token', 'skeleton-jwt')

    const auth = buildSdkAuth('user_id', 'paas_test')

    expect(auth.authKeys).toEqual(['X-User-Token', 'user_id'])
    expect(auth.headers()).toEqual({
      'X-User-Token': 'skeleton-jwt',
      user_id: 'paas_test',
    })
  })

  it('headers 应在每次调用时读取最新 token，而非闭包时的快照', () => {
    localStorage.setItem('x-user-token', 'old-token')
    const auth = buildSdkAuth('user_id', 'paas_test')

    localStorage.setItem('x-user-token', 'new-token')

    expect(auth.headers()['X-User-Token']).toBe('new-token')
  })

  it('本地无 token 时 X-User-Token 应为空串而非 undefined', () => {
    const auth = buildSdkAuth('user_id', 'paas_test')

    expect(auth.headers()['X-User-Token']).toBe('')
  })
})
