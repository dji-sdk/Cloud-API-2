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

import { describe, it, expect, beforeEach, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useFlightAreaStore } from './flightArea'

// mock authFetch，拦截能力查询请求
vi.mock('@/api/auth', () => ({
  authFetch: vi.fn(),
}))

describe('flightArea store 能力查询', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('默认 statusEditable 为 true', () => {
    expect(useFlightAreaStore().statusEditable).toBe(true)
  })

  it('后端返回 statusEditable=false 时同步到 store', async () => {
    const { authFetch } = await import('@/api/auth')
    ;(authFetch as ReturnType<typeof vi.fn>).mockResolvedValue({
      ok: true,
      json: async () => ({ statusEditable: false }),
    })
    const store = useFlightAreaStore()

    await store.loadCapabilities()

    expect(store.statusEditable).toBe(false)
    const [url] = (authFetch as ReturnType<typeof vi.fn>).mock.calls[0]
    expect(url).toContain('/api/v1/flight-areas/capabilities')
  })

  it('请求失败时保持 true 且不抛错', async () => {
    const { authFetch } = await import('@/api/auth')
    ;(authFetch as ReturnType<typeof vi.fn>).mockResolvedValue({ ok: false, status: 500 })
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    const store = useFlightAreaStore()

    await expect(store.loadCapabilities()).resolves.toBeUndefined()

    expect(store.statusEditable).toBe(true)
    expect(warn).toHaveBeenCalled()
    warn.mockRestore()
  })
})

describe('flightArea store 列表加载', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('loadAreas_shouldSetLoadErrorAndClearAreas_whenRequestFails', async () => {
    const { authFetch } = await import('@/api/auth')
    ;(authFetch as ReturnType<typeof vi.fn>).mockResolvedValue({
      ok: false,
      status: 503,
      json: async () => ({ error: '底座 SDK 未就绪：x' }),
    })
    const store = useFlightAreaStore()
    store.areas = [{
      id: 'fa_old', name: '旧数据', type: 'nfz', status: 'enable',
      content: { type: 'Feature', properties: { color: '#FF0000' }, geometry: { type: 'Polygon', coordinates: [] } },
      createdTime: 0, createdBy: 'system', updatedTime: 0, updatedBy: 'system',
    }]

    await expect(store.loadAreas()).resolves.toBeUndefined()

    expect(store.loadError).toBe('底座 SDK 未就绪：x')
    expect(store.areas).toEqual([])
    expect(store.loading).toBe(false)
  })

  it('loadAreas_shouldClearLoadError_whenRequestSucceeds', async () => {
    const { authFetch } = await import('@/api/auth')
    ;(authFetch as ReturnType<typeof vi.fn>).mockResolvedValue({
      ok: true,
      json: async () => [],
    })
    const store = useFlightAreaStore()
    store.loadError = '上次失败'

    await store.loadAreas()

    expect(store.loadError).toBeNull()
  })
})
