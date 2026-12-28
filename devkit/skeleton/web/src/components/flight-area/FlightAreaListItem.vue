<!--
  Copyright 2025-2026 DJI. All rights reserved.

  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at

      http://www.apache.org/licenses/LICENSE-2.0

  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
-->

<script setup lang="ts">
import type { FlightArea } from '@/types/flightArea'
import { FLIGHT_AREA_COLORS, FLIGHT_AREA_TYPE_LABELS, DISABLED_AREA_COLOR } from '@/types/flightArea'
import { useFlightAreaStore } from '@/stores/flightArea'
import { useToastStore } from '@/stores/toast'

const props = defineProps<{
  area: FlightArea
  selected: boolean
}>()

const store = useFlightAreaStore()
const toast = useToastStore()

/** 以底座为准时启用状态只能在底座上修改 */
const STATUS_NOT_EDITABLE_TIP = '底座不支持在此修改启用状态，请到底座上操作'
/** 切换状态失败且无后端原因时的兜底提示 */
const TOGGLE_FAILED_FALLBACK = '修改启用状态失败'
/** 删除失败且无后端原因时的兜底提示 */
const DELETE_FAILED_FALLBACK = '删除失败'

/** 开关悬浮提示：不可编辑时说明原因，否则提示下一步动作 */
function toggleTitle(): string {
  if (!store.statusEditable) {
    return STATUS_NOT_EDITABLE_TIP
  }
  return props.area.status === 'enable' ? '点击禁用' : '点击启用'
}

/** 禁用态显示灰色指示点，启用态按类型着色 */
function indicatorColor(): string {
  return props.area.status === 'disable' ? DISABLED_AREA_COLOR : FLIGHT_AREA_COLORS[props.area.type]
}

/** 切换启用/禁用状态；若当前列表存在状态筛选，切换后重新加载以保持筛选一致；失败时提示后端原因 */
async function handleToggleStatus(event: Event): Promise<void> {
  event.stopPropagation()
  if (!store.statusEditable) {
    return
  }
  const nextStatus = props.area.status === 'enable' ? 'disable' : 'enable'
  try {
    await store.editArea(props.area.id, { status: nextStatus })
  } catch (err) {
    toast.error(toErrorMessage(err, TOGGLE_FAILED_FALLBACK))
    return
  }
  if (store.filterStatus !== 'all') {
    await store.loadAreas()
  }
}

/** 确认后删除区域；失败时提示后端原因，并重新加载列表以刷新可能已过期的行 */
async function handleDelete(event: Event): Promise<void> {
  event.stopPropagation()
  if (!confirm(`确认删除「${props.area.name}」？删除后无法恢复。`)) {
    return
  }
  try {
    await store.removeArea(props.area.id)
  } catch (err) {
    toast.error(toErrorMessage(err, DELETE_FAILED_FALLBACK))
    await store.loadAreas()
  }
}

/** 从异常中提取面向用户的错误信息 */
function toErrorMessage(err: unknown, fallback: string): string {
  return err instanceof Error && err.message ? err.message : fallback
}
</script>

<template>
  <div
    class="flight-area-list-item"
    :class="{ 'flight-area-list-item--selected': selected, 'flight-area-list-item--disabled': area.status === 'disable' }"
  >
    <div class="item-indicator" :style="{ backgroundColor: indicatorColor() }" />
    <div class="item-content">
      <div class="item-name">{{ area.name }}</div>
      <div class="item-meta">{{ FLIGHT_AREA_TYPE_LABELS[area.type] }}</div>
    </div>
    <button
      class="item-toggle"
      :class="{ 'item-toggle--on': area.status === 'enable' }"
      role="switch"
      :aria-checked="area.status === 'enable'"
      :title="toggleTitle()"
      :disabled="!store.statusEditable"
      data-testid="status-toggle"
      @click="handleToggleStatus"
    >
      <span class="item-toggle-knob" />
    </button>
    <button class="item-delete" title="删除" @click="handleDelete">×</button>
  </div>
</template>

<style scoped>
.flight-area-list-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.15s;
}

.flight-area-list-item:hover {
  background: var(--app-bg-card-hover, #242d3d);
}

.flight-area-list-item--selected {
  background: var(--app-bg-card-hover, #242d3d);
  border: 1px solid var(--app-accent, #58a6ff);
}

.item-indicator {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.item-content {
  flex: 1;
  min-width: 0;
}

.item-name {
  font-size: 14px;
  color: var(--app-text, #e6edf3);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.item-meta {
  font-size: 12px;
  color: var(--app-text-secondary, #8b949e);
  margin-top: 2px;
}

.flight-area-list-item--disabled .item-name {
  color: var(--app-text-secondary, #8b949e);
}

.item-toggle {
  position: relative;
  width: 32px;
  height: 18px;
  flex-shrink: 0;
  padding: 0;
  border: none;
  border-radius: 9px;
  background: var(--app-text-secondary, #8b949e);
  cursor: pointer;
  transition: background 0.15s;
}

.item-toggle--on {
  background: var(--app-accent, #58a6ff);
}

.item-toggle-knob {
  position: absolute;
  top: 2px;
  left: 2px;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  background: #fff;
  transition: transform 0.15s;
}

.item-toggle--on .item-toggle-knob {
  transform: translateX(14px);
}

.item-delete {
  width: 24px;
  height: 24px;
  border: none;
  border-radius: 4px;
  background: transparent;
  color: var(--app-text-secondary, #8b949e);
  cursor: pointer;
  font-size: 16px;
  display: none;
  align-items: center;
  justify-content: center;
}

.flight-area-list-item:hover .item-delete {
  display: flex;
}

.item-delete:hover {
  background: rgba(248, 81, 73, 0.2);
  color: #f85149;
}

.item-toggle:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}
</style>
