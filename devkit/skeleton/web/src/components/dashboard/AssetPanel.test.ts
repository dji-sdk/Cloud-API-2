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
import { shallowMount } from '@vue/test-utils'
import AssetPanel from './AssetPanel.vue'
import DockStatusSection from './DockStatusSection.vue'
import DeviceCountBar from './DeviceCountBar.vue'
import StatGrid from './StatGrid.vue'
import DataResultSection from './DataResultSection.vue'
import type { DashboardStats } from '@/types/dashboard'

/** 构造最小可渲染的看板统计数据 */
function buildStats(): DashboardStats {
  return {
    docks: { total: 2, idle: 1, working: 0, debugging: 0, offline: 1 },
    drones: { total: 3, online: 2, offline: 1 },
    relays: { total: 1, online: 1, offline: 0, _mock: false },
    counts: { waylines: 1, personnel: { value: 1, _mock: false } },
    dataResults: {
      media: { total: 1, trend: [] },
      models: { total: 1, trend: [] },
      reports: { total: 1, trend: [], _mock: true },
    },
    tasks: { daily: [] },
    execution: { daily: [] },
    flight: { count: 0, durationMinutes: 0, distanceKm: { value: 0, _mock: false }, daily: [] },
    devices: [],
  }
}

describe('AssetPanel', () => {
  it('不再展示统计口径说明', () => {
    const wrapper = shallowMount(AssetPanel, { props: { stats: buildStats() } })
    expect(wrapper.text()).not.toContain('统计口径说明')
    expect(wrapper.find('details').exists()).toBe(false)
  })

  it('保留资产标题及各统计组件的数据', () => {
    const stats = buildStats()
    const wrapper = shallowMount(AssetPanel, { props: { stats } })
    expect(wrapper.find('.asset-panel__title').text()).toBe('资产')
    expect(wrapper.findComponent(DockStatusSection).props('docks')).toEqual(stats.docks)
    expect(wrapper.findAllComponents(DeviceCountBar).map(bar => bar.props())).toMatchObject([
      { label: '飞行器', ...stats.drones },
      { label: '中继站', total: 1, online: 1, offline: 0, mock: false },
    ])
    expect(wrapper.findComponent(StatGrid).props('counts')).toEqual(stats.counts)
    expect(wrapper.findComponent(DataResultSection).props('dataResults')).toEqual(stats.dataResults)
  })
})
