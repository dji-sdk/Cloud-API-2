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

import { describe, it, expect, afterEach, vi } from 'vitest'
import {
  installEmptyJsonBodyFallback,
  uninstallEmptyJsonBodyFallback,
} from './emptyJsonBodyFallback'

/** 私有化直播指标接口（问题单 #6 的请求路径） */
const METRICS_URL = 'http://fh2.example.test:59090/v1/privatization/live/metrics'
/** 任意其他接口，用于验证不会被误改写 */
const OTHER_URL = 'http://fh2.example.test/api/v1/other'

/** 用给定的体内容构造一个 fetch 替身 */
function stubFetch(body: string, status = 200): ReturnType<typeof vi.fn> {
  // 204/205 为 null-body 状态码，构造时不能带 body（规范限制）
  const nullBody = status === 204 || status === 205
  const fake = vi.fn(async () => new Response(nullBody ? null : body, { status }))
  vi.stubGlobal('fetch', fake)
  return fake
}

describe('emptyJsonBodyFallback', () => {
  afterEach(() => {
    uninstallEmptyJsonBodyFallback()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('metricsJson_shouldResolve_whenBodyIsEmpty', async () => {
    stubFetch('')
    installEmptyJsonBodyFallback()

    const res = await fetch(METRICS_URL)
    await expect(res.json()).resolves.toEqual({})
  })

  it('otherEndpoint_shouldKeepEmptyBody_whenBodyIsEmpty', async () => {
    stubFetch('')
    installEmptyJsonBodyFallback()

    const res = await fetch(OTHER_URL)

    expect(await res.text()).toBe('')
  })

  it('metricsJson_shouldKeepOriginalBody_whenBodyNotEmpty', async () => {
    stubFetch('{"code":0}')
    installEmptyJsonBodyFallback()

    const res = await fetch(METRICS_URL)

    await expect(res.json()).resolves.toEqual({ code: 0 })
  })

  it('errorResponse_shouldNotBeRewritten_whenStatusIsNotOk', async () => {
    stubFetch('', 500)
    installEmptyJsonBodyFallback()

    const res = await fetch(METRICS_URL)

    expect(res.status).toBe(500)
    expect(await res.text()).toBe('')
  })

  /**
   * 回归用例：204/205 是 null-body 状态码，用它们构造带 body 的 Response 会抛
   * `TypeError: Invalid response status code 204`，兜底会退化成请求失败。
   * 平台侧把指标接口改成 204 No Content 时必须仍能解析出 `{}`。
   */
  it('metricsJson_shouldResolveAsEmptyJson_whenStatusIs204', async () => {
    stubFetch('', 204)
    installEmptyJsonBodyFallback()

    const res = await fetch(METRICS_URL)

    expect(res.status).toBe(200)
    await expect(res.json()).resolves.toEqual({})
  })

  it('metricsJson_shouldResolveAsEmptyJson_whenStatusIs205', async () => {
    stubFetch('', 205)
    installEmptyJsonBodyFallback()

    const res = await fetch(METRICS_URL)

    expect(res.status).toBe(200)
    await expect(res.json()).resolves.toEqual({})
  })

  it('fetch_shouldBeRestored_whenUninstalled', async () => {
    const fake = stubFetch('')
    installEmptyJsonBodyFallback()
    uninstallEmptyJsonBodyFallback()

    expect(window.fetch).toBe(fake)
  })
})