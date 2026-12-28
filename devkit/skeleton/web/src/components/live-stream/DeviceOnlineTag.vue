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
/** 设备在线状态标签：在线为绿色，离线为灰色 */
defineProps<{
  online: boolean
}>()
</script>

<template>
  <span class="online-tag" :class="online ? 'online-tag--online' : 'online-tag--offline'">
    {{ online ? '在线' : '离线' }}
  </span>
</template>

<style scoped>
.online-tag {
  font-size: 10px;
  padding: 1px 4px;
  border-radius: 2px;
  flex-shrink: 0;
}

.online-tag--online {
  background: var(--app-success-bg);
  color: var(--app-success);
}

.online-tag--offline {
  background: var(--app-border);
  color: var(--app-text-muted);
}
</style>
