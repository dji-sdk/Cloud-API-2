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

import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import type { FlightArea, FlightAreaType, FlightAreaStatus, CreateFlightAreaRequest, UpdateFlightAreaRequest } from '@/types/flightArea'
import {
  fetchFlightAreas,
  createFlightArea,
  updateFlightArea,
  deleteFlightArea,
  fetchFlightAreaCapabilities,
} from '@/api/flightArea'

export const useFlightAreaStore = defineStore('flightArea', () => {
  const areas = ref<FlightArea[]>([])
  const selectedAreaId = ref<string | null>(null)
  const filterType = ref<FlightAreaType | 'all'>('all')
  const filterStatus = ref<FlightAreaStatus | 'all'>('all')
  const searchName = ref('')
  const loading = ref(false)
  /** 最近一次列表加载的错误信息；为 null 表示加载成功或尚未加载 */
  const loadError = ref<string | null>(null)
  /** 是否支持修改启用状态；能力未知时默认可用，避免误伤 Mock 模式 */
  const statusEditable = ref(true)

  const selectedArea = computed(() =>
    areas.value.find(a => a.id === selectedAreaId.value) ?? null
  )

  /** 按当前筛选条件加载列表；失败时清空列表并记录 loadError，不向调用方抛错 */
  async function loadAreas(): Promise<void> {
    loading.value = true
    loadError.value = null
    try {
      areas.value = await fetchFlightAreas({
        type: filterType.value === 'all' ? undefined : filterType.value,
        status: filterStatus.value === 'all' ? undefined : filterStatus.value,
        name: searchName.value || undefined,
      })
    } catch (err) {
      areas.value = []
      loadError.value = err instanceof Error ? err.message : '加载飞行区域列表失败'
    } finally {
      loading.value = false
    }
  }

  async function addArea(req: CreateFlightAreaRequest): Promise<FlightArea> {
    const created = await createFlightArea(req)
    areas.value.unshift(created)
    return created
  }

  async function editArea(id: string, req: UpdateFlightAreaRequest): Promise<void> {
    const updated = await updateFlightArea(id, req)
    const idx = areas.value.findIndex(a => a.id === id)
    if (idx >= 0) {
      areas.value[idx] = updated
    }
  }

  async function removeArea(id: string): Promise<void> {
    await deleteFlightArea(id)
    areas.value = areas.value.filter(a => a.id !== id)
    if (selectedAreaId.value === id) {
      selectedAreaId.value = null
    }
  }

  function selectArea(id: string | null): void {
    selectedAreaId.value = id
  }

  /** 拉取后端能力；失败时保持默认值，仅告警不阻断页面 */
  async function loadCapabilities(): Promise<void> {
    try {
      const caps = await fetchFlightAreaCapabilities()
      statusEditable.value = caps.statusEditable
    } catch (err) {
      console.warn('[flightArea] 能力查询失败，启用开关保持可用', err)
    }
  }

  return {
    areas, selectedAreaId, selectedArea, filterType, filterStatus, searchName, loading, loadError, statusEditable,
    loadAreas, addArea, editArea, removeArea, selectArea, loadCapabilities,
  }
})
