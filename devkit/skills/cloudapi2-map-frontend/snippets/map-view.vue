<!--
  MapView 地图组件 Vue 3 封装示例

  关键约束：
  1. Cesium 必须先于 map-sdk/index.js 加载
  2. 容器必须有显式宽高
  3. 事件必须在 load() 之前注册
  4. 卸载时 destroy()，实例不可复用
  5. 本组件不依赖 paas.js，不要调用 ensureFH2Map / FH2.loadMap
-->
<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { useFH2Config } from '@/composables/useFH2Config'
import { useSDKLoader } from '@/composables/useSDKLoader'
import { injectLink, injectScriptUMD } from '@/utils/sdk'

/** MapView 错误事件参数 */
interface MapViewError {
  code: number
  message: string
  data?: unknown
}

/** MapView 实例的最小接口（完整字段以官方文档为准） */
interface MapViewInstance {
  recenter(center: { longitude: number; latitude: number; height?: number }): void
  on(event: 'ready', cb: () => void): void
  on(event: 'error', cb: (e: MapViewError) => void): void
  load(): Promise<void>
  destroy(): void
}

/** MapView 构造参数（完整字段见 references/options.md） */
interface MapViewOptions {
  api: {
    baseUrl: string
    auth: { authKeys: string[]; headers: () => Record<string, string> }
    ws?: string
  }
  container: string | HTMLElement
  env?: { cesiumBaseUrl?: string }
  plugins?: Record<string, boolean | Record<string, unknown>>
}

declare global {
  interface Window {
    // skeleton 已在 src/types/fh2.d.ts 声明 Cesium: unknown，此处不要重复声明（否则 TS2687）
    // 非 skeleton 项目如未声明，请单独补充：Cesium?: unknown
    MapView?: new (options: MapViewOptions) => MapViewInstance
  }
}

/** 默认镜头：深圳市民中心附近 */
const DEFAULT_CENTER = { longitude: 114.0579, latitude: 22.5431, height: 5000 }

const mapEl = ref<HTMLDivElement | null>(null)
const { status, errorMsg, markReady, markError } = useSDKLoader()
let view: MapViewInstance | null = null
/** 组件是否已卸载：避免异步加载完成后在已卸载组件上继续创建地图 */
let disposed = false

/** 加载 Cesium 与地图 SDK，保证 Cesium 先完成 */
async function loadMapSdk(address: string): Promise<void> {
  if (!window.Cesium) {
    injectLink(`${address}/paasjs-demo/sdk-runtime/cesium/Widgets/widgets.css`)
    await injectScriptUMD(`${address}/paasjs-demo/sdk-runtime/cesium/Cesium.js`, 'Cesium')
  }

  injectLink(`${address}/paasjs-demo/map-sdk/index.css`)
  await injectScriptUMD(`${address}/paasjs-demo/map-sdk/index.js`, 'MapView')

  if (typeof window.MapView !== 'function') {
    throw new Error('map-sdk 已加载但未注册 window.MapView，请核对底座版本')
  }
}

onMounted(async () => {
  try {
    if (!mapEl.value) {
      throw new Error('地图容器不存在')
    }

    const cfg = useFH2Config()
    await loadMapSdk(cfg.address)
    if (disposed) return

    const auth = {
      authKeys: ['X-User-Token', ...(cfg.sdkAuthKey ? [cfg.sdkAuthKey] : [])],
      headers: () => ({
        'X-User-Token': localStorage.getItem('x-user-token') ?? '',
        ...(cfg.sdkAuthKey ? { [cfg.sdkAuthKey]: cfg.sdkAuthValue } : {}),
      }),
    }

    view = new window.MapView({
      api: { baseUrl: cfg.baseUrl, auth, ws: cfg.wssUrl },
      container: mapEl.value,
      env: { cesiumBaseUrl: `${cfg.address}/paasjs-demo/sdk-runtime/cesium/` },
      plugins: { flightArea: true },
    })

    if (disposed) {
      view.destroy()
      view = null
      return
    }

    view.recenter(DEFAULT_CENTER)
    view.on('ready', markReady)
    view.on('error', (e) => markError(new Error(`[${e.code}] ${e.message}`)))

    await view.load()
    if (disposed) {
      view?.destroy()
      view = null
    }
  } catch (e: unknown) {
    markError(e)
  }
})

onUnmounted(() => {
  disposed = true
  view?.destroy()
  view = null
})
</script>

<template>
  <div class="map-view">
    <div ref="mapEl" class="map-view__container" />
    <div v-if="status === 'loading'" class="map-view__mask">地图加载中…</div>
    <div v-else-if="status === 'error'" class="map-view__mask map-view__mask--error">
      {{ errorMsg }}
    </div>
  </div>
</template>

<style scoped>
.map-view {
  position: relative;
  width: 100%;
  height: 100%;
}

.map-view__container {
  position: absolute;
  inset: 0;
}

.map-view__container > :deep(div) {
  width: 100%;
  height: 100%;
}

.map-view__mask {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(0, 0, 0, 0.45);
  color: #fff;
}

.map-view__mask--error {
  background: rgba(120, 0, 0, 0.65);
}
</style>
