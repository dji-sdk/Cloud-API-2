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
import FlightAreaList from './FlightAreaList.vue'
import { useFlightAreaStore } from '@/stores/flightArea'

// mock authFetch，拦截重试时的列表请求
vi.mock('@/api/auth', () => ({
  authFetch: vi.fn(),
}))

describe('FlightAreaList', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('render_shouldShowEmptyState_whenNoAreasAndNoError', () => {
    const wrapper = mount(FlightAreaList)

    expect(wrapper.text()).toContain('暂无数据')
    expect(wrapper.find('[data-testid="list-retry"]').exists()).toBe(false)
  })

  it('render_shouldShowErrorAndRetry_whenLoadErrorSet', () => {
    const store = useFlightAreaStore()
    store.loadError = '底座 SDK 未就绪：x'

    const wrapper = mount(FlightAreaList)

    expect(wrapper.text()).toContain('加载失败：底座 SDK 未就绪：x')
    expect(wrapper.text()).not.toContain('暂无数据')
    expect(wrapper.find('[data-testid="list-retry"]').exists()).toBe(true)
  })

  it('retry_shouldReloadAreas_whenRetryClicked', async () => {
    const { authFetch } = await import('@/api/auth')
    ;(authFetch as ReturnType<typeof vi.fn>).mockResolvedValue({ ok: true, json: async () => [] })
    const store = useFlightAreaStore()
    store.loadError = '上次失败'

    const wrapper = mount(FlightAreaList)
    await wrapper.get('[data-testid="list-retry"]').trigger('click')
    await flushPromises()

    expect(authFetch).toHaveBeenCalledTimes(1)
    expect((authFetch as ReturnType<typeof vi.fn>).mock.calls[0][0]).toContain('/api/v1/flight-areas')
    expect(store.loadError).toBeNull()
    expect(wrapper.text()).toContain('暂无数据')
  })
})
