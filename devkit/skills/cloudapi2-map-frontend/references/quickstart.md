# MapView 快速接入

> 官方文档：<https://developer.dji.com/doc/cloud-api-2-tutorial/cn/frontend/map.html>
> 本文只覆盖文档已确认的内容；文档未列出的方法/字段标 `[需验证]`。

## 1. 组件定位

`MapView` 是**独立的地图 SDK**，提供三维地图底座，并以插件方式叠加自定义飞行区、涂鸦标注、模型和设备拓扑等能力。

- 组件**自带 SDK 资源，不依赖 `paas.js`**
- 只提供地图与绘制能力，**不含**飞行区列表、搜索、启用/停用等管理界面
- 飞行区数据的增删改查与下发见 `cloudapi2-map`（Java SDK 的 `SafetyServiceModule`）

接入前请先完成「集成前端组件」中的前置准备（项目能访问 DJI Cloud API 2 前端服务与后端网关）。

## 2. 引入 SDK 资源

将 `[服务器地址]` 替换为你的前端服务地址。**顺序不可颠倒**：

```html
<!-- 1. Cesium 全局（提供 window.Cesium） -->
<link rel="stylesheet" href="http://[服务器地址]/paasjs-demo/sdk-runtime/cesium/Widgets/widgets.css">
<script src="http://[服务器地址]/paasjs-demo/sdk-runtime/cesium/Cesium.js"></script>

<!-- 2. 地图 SDK（defer 保证 Cesium 先加载） -->
<link rel="stylesheet" href="http://[服务器地址]/paasjs-demo/map-sdk/index.css">
<script defer src="http://[服务器地址]/paasjs-demo/map-sdk/index.js"></script>
```

**约束**

- Cesium 必须先于 `map-sdk/index.js`
- 页面使用 HTTPS 时，所有资源地址也用 `https://`；后端 WebSocket 用 `wss://`
- 动态注入（Vue/Vite）时，`await` Cesium 脚本加载完成后再注入 `map-sdk/index.js`，并确保 UMD 包挂到 `window.MapView`

## 3. 容器与样式

容器必须有明确的宽高，SDK 会在容器内渲染地图：

```html
<div id="map-container"></div>
```

```css
#map-container { position: fixed; top: 0; bottom: 0; left: 0; right: 0; }
#map-container > div { width: 100%; height: 100%; }
```

`container` 支持 CSS 选择器字符串或 `HTMLElement`。

## 4. 初始化

```typescript
new MapView(options: IMapViewOptions): MapView
```

最小可用流程：`new` → `recenter`（可选）→ 注册 `ready` / `error` → `await load()`。

```javascript
var auth = {
  authKeys: ['user_id'],
  headers: { user_id: '<your-user-id>' },
  // 生产环境请换为函数形式：
  // headers: function () { return { 'X-User-Token': localStorage.getItem('x-user-token') || '' } }
}

window.addEventListener('load', async function () {
  var view = new window.MapView({
    api: {
      baseUrl: 'http://[服务器地址]:30812/gateway',
      auth: auth,
      ws: 'ws://[服务器地址]:30812/openapi/v0.9/notification/ws/v1/notifications',
    },
    container: '#map-container',
    env: {
      cesiumBaseUrl: '/paasjs-demo/sdk-runtime/cesium/',
    },
    plugins: {
      flightArea: true,   // 自定义飞行区
    },
  })

  // 初始镜头：load 之前调用，地图就绪后自动飞到该位置
  view.recenter({ longitude: 114.0579, latitude: 22.5431, height: 5000 })

  view.on('ready', function () { console.log('地图已就绪') })
  view.on('error', function (e) {
    console.error('[MapView error]', e.code, e.message, e.data)
  })

  await view.load()
})
```

## 5. 字段速查

| 字段 | 类型 | 必需 | 说明 |
|---|---|---|---|
| `api.baseUrl` | string | ✓ | 后端服务地址，例如 `http://[服务器地址]:30812/gateway` |
| `api.auth` | IAuth | ✓ | HTTP 鉴权配置，格式与其他前端组件一致（见 `options.md`） |
| `api.ws` | string | ✗ | 推送中心 WebSocket 地址，涂鸦插件据此订阅并实时刷新元素；省略则不订阅 |
| `container` | string \| HTMLElement | ✓ | 地图容器，例如 `'#map-container'` |
| `env.cesiumBaseUrl` | string | ✗ | Cesium 资源目录 URL，建议传入，例如 `/paasjs-demo/sdk-runtime/cesium/` |
| `plugins` | object | ✗ | 插件配置；整块省略则为纯地图 |

> `env.cesiumBaseUrl` 文档示例为相对路径 `/paasjs-demo/sdk-runtime/cesium/`；若页面与前端资源不同源，改用绝对 URL（`http(s)://[服务器地址]/paasjs-demo/sdk-runtime/cesium/`）。

完整字段、方法与事件见 `options.md`；插件见 `plugins.md`。

## 6. 常见错误

| 现象 | 原因 | 修复 |
|---|---|---|
| 地图空白，`error` 6003 | Cesium 未加载 / 顺序错误 / 容器无高度 / 资源 404 | 先加载 Cesium、给容器显式宽高、检查 `cesiumBaseUrl` |
| 地图请求 401 | `api.auth` 未带鉴权头或 token 过期 | 用函数形式 `headers()` 每次读取最新 token |
| 涂鸦元素不刷新 | 未传 `api.ws` | 补推送中心 WebSocket 地址 |
| 切换页面后地图异常 | 未 `destroy()` | 卸载前 `view.destroy()`，重建时重新 `new MapView()` |
