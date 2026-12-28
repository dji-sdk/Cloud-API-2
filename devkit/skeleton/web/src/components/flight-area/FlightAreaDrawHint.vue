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
import { computed } from 'vue'
import type { DrawShape } from '@/composables/useFlightAreaDraw'

/** 需要展示顶点数的形状 */
type FinishableShape = 'polygon' | 'polyline'

/** 各形状至少需要的顶点数，仅用于提示（与 useFlightAreaDraw 保持一致） */
const MIN_POINTS: Record<FinishableShape, number> = {
  polygon: 3,
  polyline: 2,
}

const props = defineProps<{
  /** 当前绘制形状，null 表示未处于绘制状态 */
  shape: DrawShape | null
  /** 多边形/折线已添加的顶点数 */
  pointCount: number
}>()

const emit = defineEmits<{
  /** 点击「取消」：放弃本次绘制 */
  cancel: []
}>()

/** 各形状的操作提示文案 */
const HINT_TEXTS: Record<DrawShape, string> = {
  polygon: '左键依次点击添加顶点，按 Enter 或右键完成，Esc 取消',
  polyline: '左键依次点击添加折线顶点（至少 2 个），按 Enter 或右键完成，Esc 取消',
  circle: '左键点击确定圆心，移动鼠标后再点一次确定半径，Esc 取消',
}

const hintText = computed(() => (props.shape ? HINT_TEXTS[props.shape] : ''))
/** 当前形状需要的最少顶点数；圆形无顶点数要求，返回 null */
const minPoints = computed(() => (props.shape && props.shape !== 'circle' ? MIN_POINTS[props.shape] : null))
</script>

<template>
  <div v-if="shape" class="draw-hint" data-testid="draw-hint">
    <span class="hint-text">{{ hintText }}</span>
    <span v-if="minPoints !== null" class="hint-count">已添加 {{ pointCount }} 个顶点（至少 {{ minPoints }} 个）</span>
    <div class="hint-actions">
      <button class="hint-btn" data-testid="draw-cancel" @click="emit('cancel')">取消</button>
    </div>
  </div>
</template>

<style scoped>
.draw-hint {
  position: absolute;
  /* 放在顶部而非底部：底部居中是用户点击添加顶点最频繁的区域，「完成」按钮在那里容易被误触；
     右侧留出画图工具条（FlightAreaDrawTools）的宽度 */
  top: 12px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 10;
  display: flex;
  align-items: center;
  gap: 12px;
  max-width: calc(100% - 240px);
  padding: 8px 12px 8px 16px;
  border-radius: 8px;
  background: var(--app-bg-card, #161b22);
  border: 1px solid var(--app-accent, #58a6ff);
  color: var(--app-text, #e6edf3);
  font-size: 13px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.4);
  /* 提示文字不能拦截地图点击；按钮单独恢复可点击 */
  pointer-events: none;
}

.hint-count {
  color: var(--app-text-secondary, #8b949e);
  white-space: nowrap;
}

.hint-actions {
  display: flex;
  gap: 8px;
  pointer-events: auto;
}

.hint-btn {
  padding: 4px 12px;
  border: 1px solid var(--fh-border-color, rgba(255, 255, 255, 0.25));
  border-radius: 6px;
  background: transparent;
  color: var(--app-text, #e6edf3);
  font-size: 13px;
  cursor: pointer;
}

.hint-btn:hover {
  background: var(--app-bg-card-hover, #242d3d);
}


</style>
