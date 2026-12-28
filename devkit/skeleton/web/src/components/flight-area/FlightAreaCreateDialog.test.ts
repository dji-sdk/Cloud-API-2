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
import FlightAreaCreateDialog from './FlightAreaCreateDialog.vue'
import type { DrawnGeometry, FlightAreaType } from '@/types/flightArea'

// mock authFetch，控制 createFlightArea 的成功/失败
vi.mock('@/api/auth', () => ({
  authFetch: vi.fn(),
}))

describe('FlightAreaCreateDialog', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  const geometry: DrawnGeometry = { type: 'Circle', coordinates: [114.06, 22.54], radius: 500 }
  const type: FlightAreaType = 'nfz'

  it('名称为空时确认按钮禁用', () => {
    const wrapper = mount(FlightAreaCreateDialog, {
      props: { type, geometry },
    })
    const btn = wrapper.find('[data-testid="confirm-btn"]')
    expect((btn.element as HTMLButtonElement).disabled).toBe(true)
  })

  it('输入名称并提交：调用 store.addArea 且 emit created', async () => {
    const { authFetch } = await import('@/api/auth')
    ;(authFetch as ReturnType<typeof vi.fn>).mockResolvedValue({
      ok: true,
      json: async () => ({
        id: 'fa_9', name: '测试圆', type, status: 'enable',
        content: { type: 'Feature', properties: { color: '#FF0000' }, geometry },
        createdTime: 0, createdBy: 'system', updatedTime: 0, updatedBy: 'system',
      }),
    })
    const wrapper = mount(FlightAreaCreateDialog, { props: { type, geometry } })
    await wrapper.find('[data-testid="name-input"]').setValue('测试圆')
    await wrapper.find('[data-testid="confirm-btn"]').trigger('click')
    // 等待异步
    await Promise.resolve()
    await wrapper.vm.$nextTick()
    await Promise.resolve()
    await wrapper.vm.$nextTick()
    expect(authFetch).toHaveBeenCalled()
    expect(wrapper.emitted('created')).toBeTruthy()
  })

  it('提交失败：显示错误且不 emit created', async () => {
    const { authFetch } = await import('@/api/auth')
    ;(authFetch as ReturnType<typeof vi.fn>).mockResolvedValue({
      ok: false,
      status: 500,
      json: async () => ({ error: '服务器错误' }),
    })
    const wrapper = mount(FlightAreaCreateDialog, { props: { type, geometry } })
    await wrapper.find('[data-testid="name-input"]').setValue('测试圆')
    await wrapper.find('[data-testid="confirm-btn"]').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('服务器错误')
    expect(wrapper.emitted('created')).toBeFalsy()
  })

  describe('禁降区折线宽度', () => {
    const polyline: DrawnGeometry = { type: 'Polyline', coordinates: [[[114.06, 22.54], [114.07, 22.55]]] }

    function mountNoland() {
      return mount(FlightAreaCreateDialog, { props: { type: 'noland', geometry: polyline } })
    }

    function confirmDisabled(wrapper: ReturnType<typeof mountNoland>): boolean {
      return (wrapper.find('[data-testid="confirm-btn"]').element as HTMLButtonElement).disabled
    }

    it('仅禁降区显示宽度输入框，默认 10 并带提示文案', () => {
      const noland = mountNoland()
      const input = noland.find('[data-testid="width-input"]')
      expect(input.exists()).toBe(true)
      expect((input.element as HTMLInputElement).value).toBe('10')
      expect(noland.text()).toContain('宽度（米）')
      expect(noland.text()).toContain('折线两侧缓冲宽度，范围 10~100 米')

      const nfz = mount(FlightAreaCreateDialog, { props: { type: 'nfz', geometry } })
      expect(nfz.find('[data-testid="width-input"]').exists()).toBe(false)
    })

    it.each([['9'], ['101'], ['10.5'], ['']])('宽度 "%s" 非法 → 确认按钮禁用', async (value) => {
      const wrapper = mountNoland()
      await wrapper.find('[data-testid="name-input"]').setValue('禁降线')
      expect(confirmDisabled(wrapper)).toBe(false)

      await wrapper.find('[data-testid="width-input"]').setValue(value)
      expect(confirmDisabled(wrapper)).toBe(true)
    })

    it.each([[10], [55], [100]])('宽度 %i 合法 → 提交体含 properties.width 与 Polyline 几何', async (width) => {
      const { authFetch } = await import('@/api/auth')
      ;(authFetch as ReturnType<typeof vi.fn>).mockResolvedValue({
        ok: true,
        json: async () => ({
          id: 'fa_10', name: '禁降线', type: 'noland', status: 'enable',
          content: { type: 'Feature', properties: { color: '#FF9900', width }, geometry: polyline },
          createdTime: 0, createdBy: 'system', updatedTime: 0, updatedBy: 'system',
        }),
      })
      const wrapper = mountNoland()
      await wrapper.find('[data-testid="name-input"]').setValue('禁降线')
      await wrapper.find('[data-testid="width-input"]').setValue(String(width))
      await wrapper.find('[data-testid="confirm-btn"]').trigger('click')
      await flushPromises()

      const body = JSON.parse((authFetch as ReturnType<typeof vi.fn>).mock.calls[0][1].body)
      expect(body.type).toBe('noland')
      expect(body.content.properties).toEqual({ color: '#FF9900', width })
      expect(body.content.geometry).toEqual(polyline)
      expect(wrapper.emitted('created')).toBeTruthy()
    })

    it('非禁降区提交体 properties 只含 color', async () => {
      const { authFetch } = await import('@/api/auth')
      ;(authFetch as ReturnType<typeof vi.fn>).mockResolvedValue({
        ok: true,
        json: async () => ({
          id: 'fa_11', name: 'n', type, status: 'enable',
          content: { type: 'Feature', properties: { color: '#FF0000' }, geometry },
          createdTime: 0, createdBy: 'system', updatedTime: 0, updatedBy: 'system',
        }),
      })
      const wrapper = mount(FlightAreaCreateDialog, { props: { type, geometry } })
      await wrapper.find('[data-testid="name-input"]').setValue('n')
      await wrapper.find('[data-testid="confirm-btn"]').trigger('click')
      await flushPromises()

      const body = JSON.parse((authFetch as ReturnType<typeof vi.fn>).mock.calls[0][1].body)
      expect(body.content.properties).toEqual({ color: '#FF0000' })
    })
  })
})
