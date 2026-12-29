# IMapViewOptions、方法与事件

> 来源：<https://developer.dji.com/doc/cloud-api-2-tutorial/cn/frontend/map.html>
> 文档未列出的方法/字段不要臆造，标 `[需验证]`。

## 1. IMapViewOptions

```typescript
new MapView(options: IMapViewOptions): MapView
```

| 字段 | 类型 | 必需 | 说明 |
|---|---|---|---|
| `api.baseUrl` | string | ✓ | 后端服务地址，例如 `http://[服务器地址]:30812/gateway` |
| `api.auth` | IAuth | ✓ | HTTP 鉴权配置，格式与其他前端组件一致 |
| `api.ws` | string | ✗ | 推送中心 WebSocket 地址，涂鸦插件据此订阅并实时刷新元素；省略则不订阅 |
| `container` | string \| HTMLElement | ✓ | 地图容器，例如 `'#map-container'` |
| `env.cesiumBaseUrl` | string | ✗ | Cesium 资源目录 URL，建议传入，例如 `/paasjs-demo/sdk-runtime/cesium/` |
| `plugins` | object | ✗ | 插件配置，见 `plugins.md`；整块省略则为纯地图 |

## 2. 鉴权（api.auth）

`IAuth` 的格式与其他前端组件一致：`authKeys` 声明需要透传的鉴权头名称，`headers` 返回请求头。

**开发期最小示例（官方文档）**

```javascript
var auth = {
  authKeys: ['user_id'],
  headers: { user_id: '<your-user-id>' },
}
```

**生产环境（推荐：函数形式，每次请求读取最新 token）**

```javascript
var auth = {
  authKeys: ['X-User-Token'],
  headers: function () {
    return { 'X-User-Token': localStorage.getItem('x-user-token') || '' }
  },
}
```

> ⚠️ 不要把 token 固定写死在对象字面量里：token 刷新后闭包仍返回旧值，地图相关请求会 401。
> 更多鉴权说明见 `cloudapi2-frontend-component` 的「配置鉴权」。

## 3. 常用方法

| 方法 | 说明 |
|---|---|
| `view.load()` | 加载地图，返回 Promise，需在注册事件监听后调用 |
| `view.recenter({ longitude, latitude, height? })` | 将镜头移动到指定位置；`load` 之前调用则在地图就绪后自动移动，`height` 为空则使用默认高度 |
| `view.destroy()` | 销毁地图并释放全部资源，销毁后需重新 `new MapView()` |
| `view.on(eventName: string, callback: (data: any) => void): void` | 注册事件监听 |

**推荐顺序**

```javascript
const view = new window.MapView(options)
view.recenter({ longitude: 114.0579, latitude: 22.5431, height: 5000 })
view.on('ready', onReady)
view.on('error', onError)
await view.load()

// 卸载时
view.destroy()
view = null
```

## 4. 事件

| 事件名 | 参数 | 说明 |
|---|---|---|
| `ready` | 无 | 地图初始化完成 |
| `error` | `{ code: number, message: string, data?: any }` | SDK 运行时错误 |

## 5. 错误码

| 错误码 | 说明 |
|---|---|
| `6003` | 地图初始化失败 |

排查方向：Cesium 是否加载且早于 map-sdk、`env.cesiumBaseUrl` 是否可达、`container` 是否存在且有宽高、WebGL 是否可用。
详见 `troubleshooting.md`。

## 6. 未在文档中列出的能力

插件内部是否暴露绘制/查询方法、MapView 是否支持主题/图层控制等，官方 MapView 文档未列出。
如用户要求这些能力，先标注 `[需验证]`，不要凭其他组件的 API 推断。
