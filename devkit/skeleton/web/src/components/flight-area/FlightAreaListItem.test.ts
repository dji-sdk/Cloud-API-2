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
import { mount, flushPromises } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import FlightAreaListItem from './FlightAreaListItem.vue'
import type { FlightArea } from '@/types/flightArea'
import { useFlightAreaStore } from '@/stores/flightArea'
import { useToastStore } from '@/stores/toast'

// mock authFetch，拦截 updateFlightArea 的 PUT 请求
vi.mock('@/api/auth', () => ({
  authFetch: vi.fn(),
}))

describe('FlightAreaListItem', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  const enabledArea: FlightArea = {
    id: 'fa_1',
    name: '测试限飞区',
    type: 'nfz',
    status: 'enable',
    content: { type: 'Feature', properties: { color: '#FF0000' }, geometry: { type: 'Polygon', coordinates: [] } },
    createdTime: 0,
    createdBy: 'system',
    updatedTime: 0,
    updatedBy: 'system',
  }

  it('点击禁用开关：发起 PUT 且携带 status=disable', async () => {
    const { authFetch } = await import('@/api/auth')
    ;(authFetch as ReturnType<typeof vi.fn>).mockResolvedValue({
      ok: true,
      json: async () => ({ ...enabledArea, status: 'disable' }),
    })

    const wrapper = mount(FlightAreaListItem, {
      props: { area: enabledArea, selected: false },
    })

    await wrapper.find('[data-testid="status-toggle"]').trigger('click')
    await flushPromises()

    expect(authFetch).toHaveBeenCalledTimes(1)
    const [url, init] = (authFetch as ReturnType<typeof vi.fn>).mock.calls[0]
    expect(url).toContain('/api/v1/flight-areas/fa_1')
    expect(init.method).toBe('PUT')
    expect(JSON.parse(init.body as string)).toMatchObject({ status: 'disable' })
  })

  it('statusEditable=false：开关禁用、提示到底座操作，点击不发起请求', async () => {
    const { authFetch } = await import('@/api/auth')
    const store = useFlightAreaStore()
    store.statusEditable = false

    const wrapper = mount(FlightAreaListItem, {
      props: { area: enabledArea, selected: false },
    })
    const toggle = wrapper.get('[data-testid="status-toggle"]')

    expect(toggle.attributes('disabled')).toBeDefined()
    expect(toggle.attributes('title')).toContain('底座')
    await toggle.trigger('click')
    await flushPromises()
    expect(authFetch).not.toHaveBeenCalled()
  })

  it('handleToggleStatus_shouldShowServerError_whenUpdateFails', async () => {
    const { authFetch } = await import('@/api/auth')
    ;(authFetch as ReturnType<typeof vi.fn>).mockResolvedValue({
      ok: false,
      status: 400,
      json: async () => ({ error: '底座不支持通过 SDK 修改区域启用状态' }),
    })
    const toast = useToastStore()

    const wrapper = mount(FlightAreaListItem, {
      props: { area: enabledArea, selected: false },
    })
    await wrapper.find('[data-testid="status-toggle"]').trigger('click')
    await flushPromises()

    expect(toast.messages.map(m => m.text)).toContain('底座不支持通过 SDK 修改区域启用状态')
    expect(toast.messages[0].type).toBe('error')
  })

  it('handleDelete_shouldShowServerErrorAndReload_whenDeleteFails', async () => {
    const { authFetch } = await import('@/api/auth')
    const fetchMock = authFetch as ReturnType<typeof vi.fn>
    fetchMock.mockImplementation(async (_url: string, init?: RequestInit) => {
      if (init?.method === 'DELETE') {
        return { ok: false, status: 502, json: async () => ({ error: '删除飞行区域失败：errorCode=1' }) }
      }
      return { ok: true, json: async () => [enabledArea] }
    })
    vi.stubGlobal('confirm', vi.fn(() => true))
    const toast = useToastStore()

    const wrapper = mount(FlightAreaListItem, {
      props: { area: enabledArea, selected: false },
    })
    await wrapper.find('.item-delete').trigger('click')
    await flushPromises()

    expect(toast.messages.map(m => m.text)).toContain('删除飞行区域失败：errorCode=1')
    // 删除失败后重新拉取列表，刷新可能已过期的行
    const getCalls = fetchMock.mock.calls.filter(([, init]) => !init || !init.method)
    expect(getCalls).toHaveLength(1)
    expect(getCalls[0][0]).toContain('/api/v1/flight-areas')
    expect(useFlightAreaStore().areas).toEqual([enabledArea])
    vi.unstubAllGlobals()
  })
})
