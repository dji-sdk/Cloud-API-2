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
import { mount } from '@vue/test-utils'
import FlightAreaDrawHint from './FlightAreaDrawHint.vue'

describe('FlightAreaDrawHint', () => {
  it('shape 为 null 时不渲染提示', () => {
    const wrapper = mount(FlightAreaDrawHint, { props: { shape: null, pointCount: 0 } })
    expect(wrapper.find('[data-testid="draw-hint"]').exists()).toBe(false)
  })

  it('多边形：提示左键加点、右键完成、Esc 取消', () => {
    const wrapper = mount(FlightAreaDrawHint, { props: { shape: 'polygon', pointCount: 0 } })
    const text = wrapper.get('[data-testid="draw-hint"]').text()
    expect(text).toContain('左键')
    expect(text).toContain('右键')
    expect(text).toContain('Esc')
    expect(text).toContain('Enter')
  })

  it('圆形：提示先点圆心、再点一次确定半径，且不提示右键', () => {
    const wrapper = mount(FlightAreaDrawHint, { props: { shape: 'circle', pointCount: 0 } })
    const text = wrapper.get('[data-testid="draw-hint"]').text()
    expect(text).toContain('圆心')
    expect(text).toContain('半径')
    expect(text).toContain('Esc')
    expect(text).not.toContain('右键')
  })
  it('多边形：展示已添加顶点数', () => {
    const wrapper = mount(FlightAreaDrawHint, { props: { shape: 'polygon', pointCount: 2 } })
    expect(wrapper.get('[data-testid="draw-hint"]').text()).toContain('已添加 2 个顶点')
  })

  it('折线：提示左键加折线顶点（至少 2 个）、Enter / 右键完成、Esc 取消', () => {
    const wrapper = mount(FlightAreaDrawHint, { props: { shape: 'polyline', pointCount: 0 } })
    const text = wrapper.get('[data-testid="draw-hint"]').text()
    expect(text).toContain('折线顶点（至少 2 个）')
    expect(text).toContain('Enter')
    expect(text).toContain('右键')
    expect(text).toContain('Esc')
    expect(text).toContain('已添加 0 个顶点（至少 2 个）')
  })

  it.each(['polygon', 'polyline', 'circle'] as const)('%s：不提供「完成」按钮，避免点顶点时误触', (shape) => {
    const wrapper = mount(FlightAreaDrawHint, { props: { shape, pointCount: 3 } })
    expect(wrapper.find('[data-testid="draw-finish"]').exists()).toBe(false)
    expect(wrapper.get('[data-testid="draw-hint"]').text()).not.toContain('点击「完成」')
  })

  it('「取消」按钮触发 cancel', async () => {
    const wrapper = mount(FlightAreaDrawHint, { props: { shape: 'circle', pointCount: 0 } })
    await wrapper.get('[data-testid="draw-cancel"]').trigger('click')
    expect(wrapper.emitted('cancel')).toHaveLength(1)
  })
})
