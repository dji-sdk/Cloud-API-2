# MapView 接入排障

> 先确认是**接入问题**还是**业务/环境问题**。若问题主体是通用报错定位与错误码字典，
> 转交 `cloudapi2-troubleshooting`。

## 1. 错误码 6003：地图初始化失败

按顺序检查：

1. **Cesium 是否加载**：`window.Cesium` 是否存在
2. **加载顺序**：Cesium 的 CSS/JS 必须先于 `map-sdk/index.css` 与 `map-sdk/index.js`
3. **资源路径**：`/paasjs-demo/sdk-runtime/cesium/` 与 `/paasjs-demo/map-sdk/` 是否 404
4. **容器**：`container` 选择器是否命中，元素是否有显式宽高
5. **WebGL**：浏览器/显卡是否禁用 WebGL，或页面处于不支持的环境
6. **`env.cesiumBaseUrl`**：传入的目录是否与实际 Cesium 资源位置一致

> `6003` 在本体系中是**双归属**，按入口区分：
> - `MapView`（本 Skill，`map-sdk/index.js` + `window.MapView`）：地图初始化失败
> - `WaylineView`（`cloudapi2-frontend-component`）：地图初始化失败（内部 Cesium 实例创建异常）
>
> `WaylineEditor` / `FlyDataReplay` 的地图初始化失败统一报 `6002`，不要与 `6003` 混用。

## 2. 地图空白 / 白屏 / 高度为 0

- 容器必须显式宽高：

```css
#map-container { position: fixed; top: 0; bottom: 0; left: 0; right: 0; }
#map-container > div { width: 100%; height: 100%; }
```

- Vue 项目检查父级链路上的 `height`；`position: absolute; inset: 0` 需要父级 `position: relative`
- 确认没有把 `container` 写成不存在的选择器

## 3. `window.MapView` 不存在

脚本 404 或 UMD 走了 CommonJS 分支：

- 确认 `map-sdk/index.js` 地址正确（是前端服务地址，不是 `:30812` 网关端口）
- Vite 环境用 UMD 注入（参考 skeleton 的 `injectScriptUMD`），加载后校验 `typeof window.MapView === 'function'`

## 4. 接口 401 / 鉴权失败

- `api.auth` 必须传，且 `headers` 推荐函数形式：

```javascript
headers: function () { return { 'X-User-Token': localStorage.getItem('x-user-token') || '' } }
```

- token 过期后固定对象里的旧值不会刷新，务必用函数形式
- 若平台还要求额外鉴权头（如 `user_id`），把 key 加到 `authKeys` 并在 `headers()` 返回

## 5. 涂鸦元素不实时刷新

`api.ws` 未传：涂鸦插件依赖推送中心 WebSocket 订阅并实时刷新元素。

```javascript
api: {
  baseUrl: '...',
  auth: auth,
  ws: 'ws://[服务器地址]:30812/openapi/v0.9/notification/ws/v1/notifications',
}
```

HTTPS 页面必须用 `wss://`，否则被 Mixed Content 拦截。

## 6. 飞行区画完但设备不生效

这是**设计上的两段式**，不是组件故障：

1. MapView 的 flightArea 插件负责绘制与图层显示
2. 数据保存到后端
3. 还必须通过 SDK 下发到设备（`syncCustomizedFlightAreas` → 轮询 `getFlightAreasSyncStatus`）

下发方式见 `cloudapi2-map`。同时注意：

- 变更不影响正在执行的航线任务，下次任务起生效
- 飞行中的飞行器返航后接收变更
- 暂不提供飞行区变更的实时消息通知，页面刷新前其他组件看到的飞行区不会更新

## 7. 与 `FH2.loadMap` 混用后地图异常

`MapView` 与 `FH2.loadMap` 是两套地图实现：

- 只需要独立地图/飞行区绘制 → 用 `MapView`
- 需要驾驶舱/设备小窗 → 用 `FH2.loadMap`（见 `cloudapi2-frontend-component`）

同一页面同时起两套地图的兼容性官方文档未说明。若出现容器被顶掉、Cesium 实例争抢、地图空白，
先移除其中一套验证；确需共存时标 `[需验证]` 并实测。

## 8. 切换页面后再次进入异常

未调用 `destroy()` 导致资源泄漏：

```javascript
view.destroy()
view = null
```

销毁后实例不可复用，必须重新 `new window.MapView()`。

## 9. `file://` 直接打开页面

Cesium WASM 与 SDK 静态资源在 `file://` 下不可用。必须通过 HTTP/HTTPS 服务访问。
