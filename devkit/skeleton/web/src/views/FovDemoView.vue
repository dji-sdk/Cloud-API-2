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
/**
 * FOV 培训驾驶舱（独立子应用）嵌入页。
 *
 * <p>保留 skeleton 顶部导航，子应用通过 iframe 加载 `/fov-demo/` 静态产物，
 * 避免与 skeleton/web 的 Cesium 版本、路由和样式耦合。
 */
const FOV_DEMO_URL = '/fov-demo/'
</script>

<template>
  <iframe
    :src="FOV_DEMO_URL"
    class="fov-demo-frame"
    title="SEI视锥"
  />
</template>

<style scoped>
.fov-demo-frame {
  display: block;
  width: 100%;
  height: 100%;
  border: 0;
  background: #080c14;
}
</style>