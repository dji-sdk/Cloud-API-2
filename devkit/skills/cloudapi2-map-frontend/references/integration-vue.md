# Vue 3 / skeleton 集成模式

> 适用于 `skeleton/web`（Vue 3 + Vite + TypeScript）或同构项目。
> MapView 是独立 SDK，**不要调用 `ensureFH2Map()` / `FH2.loadMap()`**。

## 1. 复用 skeleton 现有工具

| 能力 | skeleton 现有实现 | 用途 |
|---|---|---|
| 地址与鉴权配置 | `@/composables/useFH2Config` | `address`（前端服务地址）、`baseUrl`（网关）、`wssUrl`、`sdkAuthKey/Value` |
| 加载状态 | `@/composables/useSDKLoader` | `status` / `errorMsg` / `markReady` / `markError` |
| 注入 CSS / 脚本 | `@/utils/sdk` 的 `injectLink` / `injectScriptUMD` | 幂等加载 Cesium 与 map-sdk，并强制 UMD 挂到 window |
| 鉴权头 | `localStorage.getItem('x-user-token')` | `api.auth.headers()` 动态读取 |

非 skeleton 项目可按同样思路实现等价工具函数。

## 2. 标准步骤

1. 在 `src/views/` 新建 View（如 `MapView.vue`），容器给显式宽高
2. `onMounted`：加载 Cesium → 加载 `map-sdk` → 校验 `window.MapView`
3. 构造 `auth`（函数形式 `headers()`）与 `IMapViewOptions`
4. `new window.MapView(options)` → `recenter()` → 注册 `ready` / `error` → `await view.load()`
5. `onUnmounted`：`view.destroy()` 并置空

## 3. 组件示例

```vue
<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { useFH2Config } from '@/composables/useFH2Config'
import { useSDKLoader } from '@/composables/useSDKLoader'
import { injectLink, injectScriptUMD } from '@/utils/sdk'

/** MapView 全局类型（官方包未提供 d.ts 时先自行声明最小接口） */
interface MapViewInstance {
  recenter(center: { longitude: number; latitude: number; height?: number }): void
  on(event: 'ready' | 'error', cb: (e?: { code: number; message: string }) => void): void
  load(): Promise<void>
  destroy(): void
}

const mapEl = ref<HTMLDivElement | null>(null)
const { status, errorMsg, markReady, markError } = useSDKLoader()
let view: MapViewInstance | null = null
/** 组件是否已卸载：避免异步加载完成后在已卸载组件上继续创建地图 */
let disposed = false

onMounted(async () => {
  try {
    if (!mapEl.value) {
      throw new Error('地图容器不存在')
    }

    const cfg = useFH2Config()

    // ① Cesium 必须先于 map-sdk
    if (!window.Cesium) {
      injectLink(`${cfg.address}/paasjs-demo/sdk-runtime/cesium/Widgets/widgets.css`)
      await injectScriptUMD(`${cfg.address}/paasjs-demo/sdk-runtime/cesium/Cesium.js`, 'Cesium')
    }
    if (disposed) return

    // ② 地图 SDK（UMD，确保挂到 window.MapView）
    injectLink(`${cfg.address}/paasjs-demo/map-sdk/index.css`)
    await injectScriptUMD(`${cfg.address}/paasjs-demo/map-sdk/index.js`, 'MapView')
    if (disposed) return

    if (typeof window.MapView !== 'function') {
      throw new Error('map-sdk 已加载但未注册 window.MapView，请核对底座版本')
    }

    // ③ 鉴权：函数形式，每次请求读取最新 token
    const auth = {
      authKeys: ['X-User-Token', ...(cfg.sdkAuthKey ? [cfg.sdkAuthKey] : [])],
      headers: () => ({
        'X-User-Token': localStorage.getItem('x-user-token') ?? '',
        ...(cfg.sdkAuthKey ? { [cfg.sdkAuthKey]: cfg.sdkAuthValue } : {}),
      }),
    }

    // ④ 初始化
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

    view.recenter({ longitude: 114.0579, latitude: 22.5431, height: 5000 })
    view.on('ready', () => markReady())
    view.on('error', (e) => markError(new Error(`[${e?.code}] ${e?.message}`)))

    await view.load()
    if (disposed) {
      view?.destroy()
      view = null
    }
  } catch (e) {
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
  <div class="map-page">
    <div ref="mapEl" class="map-container" />
    <div v-if="status === 'loading'" class="map-mask">地图加载中…</div>
    <div v-else-if="status === 'error'" class="map-mask">{{ errorMsg }}</div>
  </div>
</template>

<style scoped>
.map-page { position: relative; width: 100%; height: 100%; }
.map-container { position: absolute; inset: 0; }
.map-container > :deep(div) { width: 100%; height: 100%; }
.map-mask {
  position: absolute; inset: 0; display: flex;
  align-items: center; justify-content: center;
  background: rgba(0, 0, 0, 0.45); color: #fff;
}
</style>
```

## 4. 类型声明

若 `window.MapView` 没有官方 `.d.ts`，在 `src/types/` 下补最小声明，避免 `any`：

```typescript
declare global {
  interface Window {
    // skeleton 已在 src/types/fh2.d.ts 声明 Cesium: unknown，此处不要重复声明（否则 TS2687）
    // 非 skeleton 项目如未声明，请单独补充：Cesium?: unknown
    MapView?: new (options: MapViewOptions) => MapViewInstance
  }
}
```

字段以 `options.md` 为准，未确认的字段不要声明。

## 5. 常见坑

- **不要复用 paas.js 的地图初始化**：本组件不依赖 `paas.js`，也不需要 `initConfig` / `initNotifyCenter`
- **不要省略 `await load()`**：`load()` 返回 Promise，未 await 时后续绘制可能早于地图就绪
- **卸载必须 `destroy()`**：路由切换不销毁会导致 Cesium/WebGL 资源泄漏
- **容器高度**：Vue 根链路上任何一层没有高度都会让地图高度为 0
- **同一页面多实例**：文档未说明支持多实例；需要多地图时先在容器/实例层面隔离并标 `[需验证]`
