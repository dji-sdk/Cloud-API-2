---
name: cloudapi2-map-frontend
description: |
  DJI Cloud API 2 地图前端组件（独立地图 SDK MapView）接入助手。当用户要在 Vue 3 / 独立 HTML 页面中接入
  `window.MapView`（`map-sdk/index.js` + Cesium），或问地图容器、`IMapViewOptions`、`api.baseUrl`/`api.auth`/`api.ws`、
  `env.cesiumBaseUrl`、`view.recenter()`、`view.load()`、`view.destroy()`、地图插件 `doodle`/`flightArea`/`model`/`topo`、
  自定义飞行区绘制与图层、地图事件 `ready`/`error`、错误码 6003 时调用。
  触发词：MapView、地图组件、地图 SDK、map-sdk/index.js、map-container、IMapViewOptions、地图初始化、
  地图容器、三维地图、Cesium 地图、地图插件、plugins.flightArea、plugins.doodle、plugins.model、plugins.topo、
  flightArea、doodle、recenter、cesiumBaseUrl、6003、地图初始化失败、自定义飞行区绘制、限飞区绘制、作业区绘制、禁降区绘制。
  不触发：paas.js 的 `FH2.loadMap` 地图微应用、驾驶舱、设备小窗（→ cloudapi2-frontend-component）；
  Java SDK 的 `SafetyServiceModule`/`ElementModule`、飞行区下发同步（→ cloudapi2-map）；
  通用报错/错误码排障（→ cloudapi2-troubleshooting）。
version: 0.1.0
author: DJI Cloud API 2 Team
---

# DJI Cloud API 2 地图前端组件（MapView）接入助手

## 这个 Skill 是干什么的

帮集成商开发者在 **Vue 3 / 独立 HTML** 项目中正确接入 DJI Cloud API 2 的**独立地图 SDK `MapView`**：
加载 Cesium 与 `map-sdk` 资源、创建三维地图底座、按需装配插件（涂鸦标注 / 自定义飞行区 / 模型 / 设备拓扑），并处理事件、销毁与鉴权。

**核心认知**：`MapView` 是**组件自带资源的独立地图 SDK**，**不依赖 `paas.js`**；它只提供地图与绘制能力，
不包含飞行区列表、搜索、启用/停用等管理界面。飞行区保存后仍然要**下发到设备**才生效。

权威来源：<https://developer.dji.com/doc/cloud-api-2-tutorial/cn/frontend/map.html>

## 何时触发

- 用户要在页面中接入 / 嵌入 DJI 地图组件（`MapView`、`window.MapView`、三维地图底座）
- 用户要加载 `map-sdk/index.js`、`map-sdk/index.css`，或问 Cesium 资源怎么引入
- 用户要配置 `IMapViewOptions`：`api.baseUrl`、`api.auth`、`api.ws`、`container`、`env.cesiumBaseUrl`、`plugins`
- 用户要使用地图插件：`doodle`（涂鸦标注）、`flightArea`（自定义飞行区）、`model`（模型图层）、`topo`（设备拓扑）
- 用户要在页面上绘制限飞区 / 作业区 / 禁降区，或问绘制时的校验规则
- 用户要调用 `view.load()` / `view.recenter()` / `view.destroy()`，或监听 `ready` / `error`
- 用户遇到地图报错 6003、地图不显示、容器尺寸异常、鉴权 401 等接入问题

## 不触发

- 用户问 `FH2.loadMap`、`paas.js`、驾驶舱、设备小窗、航线编辑器/预览/回放 → `cloudapi2-frontend-component`
- 用户要写 **Java 代码**管理飞行区、离线地图、解锁证书、地图元素（`SafetyServiceModule` / `ElementModule`）→ `cloudapi2-map`
- 用户要**把飞行区下发到设备**、轮询同步状态 → `cloudapi2-map`
- 用户的问题主体是报错定位 / 错误码字典 / 排障流水线 → `cloudapi2-troubleshooting`
- 通用前端问题（Vue/React/Webpack/Cesium 自身用法）→ 不触发本 Skill

## 核心规则

### 规则 1：MapView 是独立 SDK，不是 paas.js 的 `FH2.loadMap`

| | `MapView`（本 Skill） | `FH2.loadMap`（frontend-component） |
|---|---|---|
| 全局对象 | `window.MapView` | `window.FH2.loadMap` |
| 资源 | `map-sdk/index.js` + Cesium | `paas.js` + FH2 地图微应用 |
| 依赖 paas.js | ❌ 不依赖 | ✅ 依赖 |
| 挂载 | 自定义 `container`（如 `#map-container`） | `#map-app-global` |
| 用途 | 独立三维地图底座 + 插件绘制 | 驾驶舱 / 设备小窗的地图上下文 |

**不要把两套初始化代码混用**：需要独立地图与飞行区绘制时用 `MapView`；接驾驶舱/设备小窗时用 `FH2.loadMap`。
同一页面同时起两套地图的兼容性官方文档未说明，若确需共存先标 `[需验证]` 并实测容器与 Cesium 实例。

### 规则 2：资源加载顺序固定，Cesium 必须早于 map-sdk

```html
<!-- 1. Cesium 全局（提供 window.Cesium） -->
<link rel="stylesheet" href="http://[服务器地址]/paasjs-demo/sdk-runtime/cesium/Widgets/widgets.css">
<script src="http://[服务器地址]/paasjs-demo/sdk-runtime/cesium/Cesium.js"></script>

<!-- 2. 地图 SDK（defer 保证 Cesium 先加载） -->
<link rel="stylesheet" href="http://[服务器地址]/paasjs-demo/map-sdk/index.css">
<script defer src="http://[服务器地址]/paasjs-demo/map-sdk/index.js"></script>
```

Vue/Vite 项目中动态注入时，**必须先 await Cesium 脚本加载完成**，再注入 `map-sdk/index.js`，
并用 UMD 方式确保挂到 `window.MapView`。

### 规则 3：容器必须有显式宽高

`container` 是必填项（`string | HTMLElement`）。容器没有宽高时地图不渲染或高度为 0：

```css
#map-container { position: fixed; top: 0; bottom: 0; left: 0; right: 0; }
#map-container > div { width: 100%; height: 100%; }
```

### 规则 4：初始化顺序 —— 先 `new` + 注册事件 + `recenter`，最后 `load()`

```js
const view = new window.MapView({ /* options */ })

// recenter 在 load 之前调用：地图就绪后自动飞到该位置
view.recenter({ longitude: 114.0579, latitude: 22.5431, height: 5000 })

view.on('ready', () => { /* 地图已就绪 */ })
view.on('error', (e) => { console.error(e.code, e.message, e.data) })

await view.load()
```

- `load()` 返回 Promise，**必须在注册事件监听之后调用**
- `recenter()` 的 `height` 可省略，省略时使用默认高度
- `ready` / `error` 是文档列出的两个事件；错误码 `6003` 表示地图初始化失败

### 规则 5：插件按需装配，不传即不加载

`plugins` 整块可省略（纯地图）。每个插件传 `true` 使用默认配置，或传配置对象：

| 插件 | 能力 |
|---|---|
| `doodle` | 涂鸦标注：点、线、面、圆等地图元素的绘制与编辑 |
| `flightArea` | 自定义飞行区：限飞区、作业区、禁降区的绘制与图层显示 |
| `model` | 模型图层 |
| `topo` | 设备拓扑连线，参数与航线组件的 `map.topo` 一致 |

`api.ws`（推送中心 WebSocket）是**涂鸦插件实时刷新元素**的前提；省略则不订阅。

### 规则 6：飞行区保存 ≠ 设备生效

地图组件只负责**绘制与图层显示**；飞行区数据通过 `SafetyServiceModule` 相关接口保存到后端后，
仍需**下发到设备**（sync）并由设备侧生效。数据增删改查与下发见 `cloudapi2-map`。

### 规则 7：销毁必须调用 `destroy()`

切页面 / 路由 / 重建地图前调用 `view.destroy()` 释放资源；销毁后实例不可复用，必须重新 `new window.MapView()`。

## 决策树路由

```
用户问题
├─ 怎么引入 Cesium / map-sdk 资源、容器怎么设
│    → references/quickstart.md
├─ IMapViewOptions 每个字段怎么填 / auth 怎么写 / 常用方法 / 事件 / 6003
│    → references/options.md
├─ doodle / flightArea / model / topo 插件怎么配
│    → references/plugins.md
├─ 飞行区类型、绘制校验、CRUD 接口、生效规则
│    → references/flight-area.md
├─ 在 skeleton/web（Vue 3）里怎么封装与销毁
│    → references/integration-vue.md
├─ 地图不显示 / 白屏 / 401 / 与 FH2.loadMap 混用 / 其他接入坑
│    → references/troubleshooting.md
├─ 要写 Java 代码管理飞行区或下发设备
│    → 转交 cloudapi2-map
├─ 要接 paas.js / 驾驶舱 / 设备小窗 / 其他前端组件
│    → 转交 cloudapi2-frontend-component
└─ 报错定位 / 错误码排查
     → 转交 cloudapi2-troubleshooting
```

## 工作流

本 Skill 遵循 `skills/_shared/sop-template.md` 定义的 7 章节 SOP，按 L1/L2/L3 自动选档。

本 Skill 的特化要求：

- **Ch2 方案确认**：先确认接入形态（独立 HTML / Vue 3）、需要的插件，以及三个实际字段：`api.baseUrl`（后端网关）、`api.ws`（推送中心 WebSocket）、`env.cesiumBaseUrl`（Cesium 资源目录）；前端资源地址按 `frontHost` 拼 `map-sdk` / Cesium 路径
- **Ch5 代码生成**：按「资源 → 容器 → 初始化 → 事件 → 插件」顺序输出；缺地址时先问，禁止编造 IP / 端口 / token
- **Ch6 验证**：检查 Cesium 是否先于 map-sdk、容器是否有宽高、事件是否在 `load()` 前注册、是否在卸载时 `destroy()`

## 反幻觉规则

1. **来源可溯**：API 名称、字段、事件、错误码必须来自官方 MapView 文档或 `references/`，不得凭印象扩展
2. **禁止编造**：只使用文档列出的 `load` / `recenter` / `destroy` / `on` 与 4 个插件；未在文档中出现的插件方法一律标 `[需验证]`
3. **不确定标 `[需验证]`**：MapView 与 `FH2.loadMap` 同页共存、插件配置对象的完整字段、非 6003 的错误码等未经文档确认的内容，必须显式标注
4. **区分组件边界**：`MapView` ≠ `FH2.loadMap` ≠ Java `SafetyServiceModule`；输出前先确认用户要的是哪一层

## 共享规范

> 跨 Skill 共享约束见 `skills/_shared/constraints-common.yaml`。
> 跨 Skill 路由规则见 `skills/_shared/skill-routing.md`。当发现用户意图属于其他 Skill 职责时，按转交协议切换。
> 输出格式见 `skills/_shared/output-format.md`。Reference 按需懒加载，不要一次性读取所有 references/。
