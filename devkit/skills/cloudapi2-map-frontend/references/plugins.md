# MapView 插件

> 来源：<https://developer.dji.com/doc/cloud-api-2-tutorial/cn/frontend/map.html>
> 通过 `plugins` 按需装配插件，不需要的插件不要传，对应能力不会加载。

## 1. 装配方式

每个插件可传 `true` 使用默认配置，或传入配置对象：

```javascript
var view = new window.MapView({
  // ...
  plugins: {
    doodle: true,          // 涂鸦标注
    flightArea: true,      // 自定义飞行区
    model: true,           // 模型图层
    topo: { /* 与航线组件 map.topo 参数一致 */ },
  },
})
```

`plugins` 整块省略时为纯地图。

## 2. 插件一览

| 插件 | 说明 |
|---|---|
| `doodle` | 涂鸦标注：点、线、面、圆等地图元素的绘制与编辑 |
| `flightArea` | 自定义飞行区：限飞区、作业区、禁降区的绘制与图层显示 |
| `model` | 模型图层 |
| `topo` | 设备拓扑连线，参数与航线组件的 `map.topo` 一致 |

## 3. doodle（涂鸦标注）

- 负责点、线、面、圆等地图元素的绘制与编辑
- 需要**实时刷新**元素时，必须同时传 `api.ws`（推送中心 WebSocket 地址）；省略则不订阅
- 文档未列出涂鸦插件的独立方法，若用户要求程序化增删元素，标 `[需验证]`，不要臆造 API

```javascript
api: {
  baseUrl: 'http://[服务器地址]:30812/gateway',
  auth: auth,
  ws: 'ws://[服务器地址]:30812/openapi/v0.9/notification/ws/v1/notifications',
},
plugins: {
  doodle: true,
},
```

## 4. flightArea（自定义飞行区）

`plugins.flightArea` 传 `true` 使用默认配置即可启用。插件负责：

- 限飞区 / 作业区 / 禁降区的绘制
- 飞行区图层显示
- 绘制时的校验与提示

飞行区类型、校验规则、CRUD 接口与生效限制见 `flight-area.md`。

## 5. model（模型图层）

```javascript
plugins: {
  model: true,
}
```

文档仅说明其能力为「模型图层」，未列出配置字段；需要自定义配置时标 `[需验证]`。

## 6. topo（设备拓扑）

设备拓扑连线插件，参数与**航线组件**的 `map.topo` 一致。航线组件中 `map.topo` 的已知字段包括：

| 字段 | 类型 | 说明 |
|---|---|---|
| `snList` | string[] | 初始显示的设备 SN 列表 |

```javascript
plugins: {
  topo: {
    snList: ['SN-A', 'SN-B'],
  },
},
```

> 更完整的 `map.topo` 参数以 `cloudapi2-frontend-component` 的航线组件文档为准；
> MapView 侧是否存在运行时切换拓扑的方法，官方文档未列出，标 `[需验证]`。
