# 驾驶舱（Cockpit）

驾驶舱提供实时视频直播、飞行状态监控与飞行控制功能，并支持**模块显隐配置**（`cockpitConfig`）与**主题定制**（`theme`）。是所有组件里 **DOM 结构最复杂** 的一个 —— 必须严格遵循嵌套层级，否则视频/地图/侧栏会错位或不显示。

> **PaaS 鉴权说明**：驾驶舱依赖 FH2 全局加载流程。调用 `loadCockpit` 之前需先调用 `FH2.initNotifyCenter(wssUrl, auth)` 与 `FH2.loadMap(serverUrl, auth, wssUrl)`，FH2 内部会把 `auth` 缓存并自动透传给驾驶舱、project-app 子应用以及 packages 内置 request 单例 —— 所有 HTTP / WebSocket 请求都会自动带上 `auth.headers()` 返回的鉴权头（例如 `X-User-Token`）。调用方**无需**逐个接口配置鉴权，但**必须**在加载前自行 `localStorage.setItem('x-user-token', token)` 让闭包能取到 token。

## 一、前置条件

- 已加载 `paas.js`
- 已调用 `FH2.initConfig`（见下方第七节完整初始化流程）
- 已在 `localStorage` 写入鉴权 token（供下方 `auth.headers` 闭包读取）

## 二、DOM 容器（**严格按此结构**）

```html
<div class="fh2-container">
  <!-- 驾驶舱头部组件 teleport 目标 -->
  <div id="cockpit-header-container"></div>
  <div class="project-details router-cockpit">
    <!-- 项目数据中转层容器 -->
    <div id="project-app-container"></div>
    <!-- 页面中间区域容器 -->
    <div id="project-middle-container"></div>
    <div id="project-right-micro-app" class="right-micro-app">
      <div class="maps-micro-app">
        <div class="cockpit-left-border-container"></div>
        <div id="project-map-app-placeholder" class="map-app-placeholder">
          <div class="cockpit-dock-live-container"></div>
          <!-- 地图组件全局容器 -->
          <div id="map-app-global" class="map-app-container"></div>
          <div class="cockpit-bottom-border-container"></div>
        </div>
      </div>
      <div class="project-right">
        <!-- 驾驶舱组件容器（loadCockpit 的挂载目标） -->
        <div id="cockpit-app-container"></div>
      </div>
    </div>
  </div>
</div>
```

**关键 ID（必须存在，不能改名）**：

| ID | 用途 |
|---|---|
| `cockpit-header-container` | 驾驶舱头部 teleport 目标 |
| `project-app-container` | 项目数据中转层（拓扑/项目数据），必须存在 |
| `project-middle-container` | 中间区域容器 |
| `map-app-global` | 地图（FH2.loadMap 挂这里） |
| `cockpit-app-container` | 驾驶舱主体（loadCockpit 的 domId） |

## 三、关键 CSS（容器必须撑开）

```css
/* qiankun 微应用容器高度修复 —— 必须加，否则驾驶舱内容塌陷 */
#__qiankun_microapp_wrapper_for_cockpit_app__,
#__qiankun_microapp_wrapper_for_cockpit_app__ > div { height: 100% !important; }

.fh2-container { display: flex; flex-direction: column; height: 100vh; width: 100vw; }
#project-app-container > div, .map-app-container > div { width: 100%; height: 100%; }
.project-details { position: relative; width: 100%; display: flex; flex: 1; overflow: hidden; }
.project-details .right-micro-app { position: relative; display: flex; flex: 1; }
/* 地图加载坞：地图 micro-app 先 mount 于此再被搬进驾驶舱。
   用 flex:0 1 auto（不抢空间），避免地图隐藏/未搬运时空坞预留全屏占位。 */
.project-details .right-micro-app .maps-micro-app { display: flex; flex: 0 1 auto; height: 100%; }
.project-details .right-micro-app .map-app-placeholder { flex: 1; position: relative; display: flex; flex-direction: column; height: 100%; }
.project-details .right-micro-app .map-app-container { height: 100%; min-height: 0; }
/* 驾驶舱容器恒定占满剩余宽度（min-width:0 允许内部 flex 收缩） */
.project-right { display: flex; flex-direction: column; height: 100%; flex: 1; min-width: 0; }
#cockpit-app-container { height: 100%; }
```

> **注意**：`.maps-micro-app` 使用 `flex: 0 1 auto`（而非旧版 `flex: 1`），避免地图未搬运时空坞占位全屏。`.project-right` 新增 `flex: 1; min-width: 0;` 确保驾驶舱占满剩余宽度且内部 flex 可收缩。

## 四、加载驾驶舱

```typescript
loadCockpit(domId: string, params: ICockpitParams): void
```

> ⚠️ `loadCockpit` 返回值是 **`void`**，不要调用返回值上的 `getVideoType()`/`captureVideoFrame()`——`fh2.d.ts` 类型定义与真实接入代码（skeleton/web 的 `CockpitView.vue`）均未使用任何返回值。若需要获取视频类型/截帧，请通过 `cockpitConfig`/事件回调等其它机制（具体以平台方提供的最新 API 为准），不要假设 `loadCockpit` 的调用结果上挂了这两个方法。

**ICockpitParams**：

| 字段 | 类型 | 必需 | 说明 |
|---|---|---|---|
| `gateway_sn` | string | Y | 基站/机场序列号 |
| `drone_sn` | string | **N**（`fh2.d.ts` 为 `drone_sn?: string`，真实代码允许传空字符串） | 无人机序列号；虽然类型上可选，建议业务层仍尽量传入真实值以保证视频/遥测正常关联 |
| `map` | boolean | N | 是否显示地图，默认 `true` |
| `cockpitConfig` | CockpitConfig | N | 模块显隐 / 子功能开关 / 自定义按钮 / 布局配置 / 集成商跳转地址（`waylinePlanUrl`、`cameraAuthVerifyUrl`），详见下方「模块显隐配置」 |
| `theme` | string \| object | N | 主题定制：内置预设名或扁平 token 对象，详见下方「主题定制」 |

## 五、模块显隐配置（cockpitConfig）

> 字段明细对齐官方文档 <https://developer.dji.com/doc/cloud-api-2-tutorial/cn/frontend/cockpit-config.html>，表格中的「状态」列含义：
> ✅ **已生效** ｜ 🚧 **后续版本开放**（写入会被 merge 进配置，不报错、当前 UI 无效果，版本开放后零改动生效） ｜ ⚠️ **默认隐藏**（当前阶段例外）

驾驶舱由 5 个顶层模块组成，通过 `cockpitConfig` 可以控制显隐和子功能：

| 模块 ID | 说明 |
|---|---|
| `topBar` | 顶栏：功能入口按钮组（设备列表、告警、航线等） |
| `mainLive` | 主视频区：主相机直播画面 + 飞行操控 |
| `subLive` | 辅视频区：机场直播 / 遥控器直播 / AI 链接 |
| `map` | 地图：飞行地图 |
| `deviceList` | 设备列表：设备卡片与管理操作（**当前阶段默认隐藏**） |

**三个通用原则**：

1. **缺省全开**：未配置的字段保持默认打开，只有显式设 `false` / `{ visible: false }` 才关闭对应功能
2. **`deviceList` 例外**：模块与顶栏入口当前均默认隐藏，不适用缺省全开；**不要**配 `visible: true` 强行打开（无效），等后续版本开放
3. **子功能类型不统一**：`topBar.features.*` 是**布尔**（`customButtons` 为数组）；`mainLive` 的**区域级**开关（`leftToolbar`/`rightToolbar`/`flightControls`/`bottomLeftInfo`/`overlay`/`gimbalTools`/`lightMode`）是 **`{ visible?: boolean }` 对象**，而 `footerItems` 内的项又是**布尔**（`customButtons` 为数组）。历史设计差异，类型用错不会报错但也不生效

### 5.1 顶层结构

```typescript
interface CockpitConfig {
  modules?: {
    topBar?:     ModuleConfig & { features?: TopBarFeatures }
    mainLive?:   ModuleConfig & { features?: MainLiveFeatures }
    subLive?:    ModuleConfig & { features?: SubLiveFeatures }
    map?:        ModuleConfig & { features?: MapFeatures }
    deviceList?: ModuleConfig & { features?: DeviceListFeatures }
  }
  layout?: LayoutConfig
  theme?: ThemeConfig            // 预留，当前版本未生效（主题定制走 loadCockpit 的 theme 参数 / FH2.setCockpitTheme，见第六节）
  extensions?: ExtensionConfig[] // 预留，当前版本未生效
  liveScreen?: LiveScreenConfig  // 预留，当前版本未生效
  waylinePlanUrl?: string        // 集成商航线库/飞行任务创建页（顶层字段，不在 modules 内）
  cameraAuthVerifyUrl?: string   // 外接摄像头验密页（顶层字段，不在 modules 内）
}

interface ModuleConfig {
  visible?: boolean   // 是否显示整个模块，默认 true
  gridCols?: number   // 网格列数（grid 布局时生效），默认 1
}

interface FeatureToggle {
  visible?: boolean   // 是否可见，默认 true
}
```

### 5.2 顶栏 `topBar`

| 字段（`modules.topBar.features.*`） | 类型 | 默认 | 状态 | 说明 |
|---|---|---|---|---|
| `deviceList` | boolean | true | ⚠️ 入口默认隐藏 | 设备列表入口（随 `deviceList` 模块后续开放，当前配置无可见效果） |
| `alertRecord` | boolean | true | ✅ | 告警记录入口 |
| `relayTask` | boolean | true | ✅ | 任务接力入口 |
| `wayline` | boolean | true | ✅ | 航线规划入口（跳转目标由 `waylinePlanUrl` 决定，见 5.8） |
| `droneStatus` | boolean | true | ✅ | 飞机状态遥测条（延迟/图传/RTK/电量） |
| `layout` | boolean | true | 🚧 | 布局切换 |
| `shortcutKey` | boolean | true | 🚧 | 快捷键说明 |
| `settings` | boolean | true | 🚧 | 设置入口 |
| `customButtons` | `CockpitCustomButton[]` | `[]` | ✅ | 自定义按钮，渲染于顶栏右侧（见 5.6） |

### 5.3 主视频区 `mainLive`

区域级开关（注意值为 `FeatureToggle` 对象，不是布尔）：

| 字段（`modules.mainLive.features.*`） | 类型 | 默认 | 状态 | 说明 |
|---|---|---|---|---|
| `leftToolbar` | `FeatureToggle` | 可见 | ✅ | footer 竖向工具栏（云台/激光/AI/灯光，视觉最左） |
| `rightToolbar` | `FeatureToggle` | 可见 | ✅ | 相机参数 / 镜头 / 红外叠加层 |
| `flightControls` | `FeatureToggle` | 可见 | ✅ | 飞行操控扩展区（右下角起飞/急停等）—— 只读模式设为不可见 |
| `bottomLeftInfo` | `FeatureToggle` | 可见 | ✅ | 左下角设备信息 |
| `overlay` | `FeatureToggle` | 可见 | ✅ | 画面叠加层（HUD 信息） |
| `gimbalTools` | `FeatureToggle` | 可见 | 🚧 | 云台工具组（云台/变焦/激光/IR/AI/PSDK） |
| `lightMode` | `FeatureToggle` | 可见 | 🚧 | 灯光/特殊模式组（降落伞/爆闪灯等） |

`footerItems` 逐项开关（除 `customButtons` 为数组外，其余 key 均为**布尔**，未配置的 key 默认全开）：

| key | 说明 | key | 说明 |
|---|---|---|---|
| `gimbalSet` | 云台设置 | `psdk` | PSDK 入口 |
| `mouseFirstAngle` | 鼠标优先角度 | `parachute` | 降落伞 |
| `spotOn` | 一键指点 | `ar` | AR 投射 |
| `multiPayload` | 多负载控制 | `flashLed` | 爆闪灯 |
| `laser` | 激光打点 | `nightLight` | 夜航灯 |
| `rng` | 激光测距（RNG） | `stealthMode` | 隐蔽模式 |
| `irThermometer` | 红外区域测温 | `fts` | 飞行终止系统（FTS） |
| `ai` | AI 目标识别 / 智能跟踪 | `customButtons` | 自定义按钮（渲染于 footer/leftToolbar 区，见 5.6） |
| `aiSearch` | AI 大模型搜索 | `ea700` | 妙算 3（EA700） |

**单项最终可见 = 组开关（`gimbalTools`/`lightMode`）&& 该 item 开关 && 设备能力**。`footerItems` 只做配置层门控，不改变设备能力判断 —— 设备不支持的能力即使配 `true` 也不会出现。

### 5.4 辅视频区 `subLive`

| 字段（`modules.subLive.features.*`） | 类型 | 默认 | 状态 | 说明 |
|---|---|---|---|---|
| `dockLive` | boolean | true | ✅ | 机场直播 Tab |
| `assistantLive` | boolean | true | ✅ | 遥控器直播 Tab |
| `customTabs` | `Array<{id,label,componentId}>` | `[]` | 🚧 | 自定义 Tab（`componentId` 对应插件中心注册的组件名） |

### 5.5 地图 `map` 与设备列表 `deviceList`

地图当前**只支持整体显隐**（`modules.map.visible: false`），`features` 子功能均为后续版本开放：

| 字段（`modules.map.features.*`） | 类型 | 默认 | 状态 | 说明 |
|---|---|---|---|---|
| `drawTools` | boolean | true | 🚧 | 画点线面圆 |
| `search` | boolean | true | 🚧 | 地图搜索 |
| `layerSwitch` | boolean | true | 🚧 | 图层切换 |
| `measure` | boolean | true | 🚧 | 测距 |
| `fullscreen` | boolean | true | 🚧 | 全屏 |

设备列表模块整体默认隐藏，以下 `features` 写入会被 merge，但模块开放前无可见效果（开放后无需改代码）：

| 字段（`modules.deviceList.features.*`） | 类型 | 默认 | 状态 | 说明 |
|---|---|---|---|---|
| `deviceCard` | boolean | true | ✅（受模块隐藏限制） | 设备卡片 |
| `addRemoveDevice` | boolean | true | ✅（受模块隐藏限制） | 添加/移除设备按钮（`false` = 只读） |
| `filter` | boolean | true | 🚧 | 过滤 |
| `sort` | boolean | true | 🚧 | 排序 |

### 5.6 自定义按钮 `CockpitCustomButton`

仅支持注入两处：

- `modules.topBar.features.customButtons` → 渲染于**顶栏右侧**
- `modules.mainLive.features.footerItems.customButtons` → 渲染于 **footer(leftToolbar 区)**

```typescript
interface CockpitCustomButton {
  id: string          // 必填，同一区域 id 不可重复
  name: string        // 必填，显示于图标下方或 Tooltip
  tips?: string       // 可选，hover 提示
  iconUrl?: string    // 可选，缺省时显示 name 首字
  forwardUrl?: string // 可选，点击后新标签页跳转（仅 http/https）
  cb?: () => void     // 可选，点击回调
}
```

**点击行为规则**：

1. `forwardUrl` 非空 → 先 `window.open(forwardUrl, '_blank', 'noopener,noreferrer')` 跳转
2. `cb` 非空 → 执行回调（与 `forwardUrl` **不互斥**，两者都配则都触发）
3. 两者都为空 → 点击无效（按钮仍可见）

> **注意**：`cb` 是函数，JSON 序列化时会被丢弃。用 `setCockpitConfig`（JSON 传递）只能配 `forwardUrl`；需要回调的按钮必须在 `loadCockpit` 时通过代码传入。

### 5.7 布局 `layout`

| 字段 | 类型 | 默认 | 说明 |
|---|---|---|---|
| `mode` | `'splitpanes' \| 'grid'` | `'splitpanes'` | 布局模式 |
| `splitRatios.primary` | number | 70 | 主区域宽度比例（0-100） |
| `splitRatios.secondary` | number | 30 | 辅区域宽度比例（0-100） |
| `splitRatios.map` | number | 55 | 地图高度比例（0-100） |
| `splitRatios.subLive` | number | 45 | 辅视频高度比例（0-100） |
| `defaultMainView` | `'main' \| 'map' \| 'sub_live'` | `'main'` | 默认主视图 |

### 5.8 航线库地址 `waylinePlanUrl`

`CockpitConfig` **顶层字段**（与 `layout` 同级，**不要写进 `modules`**）。点击顶栏航线入口（`topBar.features.wayline`）确认跳转时，`openPlan` 读取该字段决定目标：

- 配置且去空白后非空 → `openUrlInFh2(waylinePlanUrl)` 跳转
- 未配置 / 为空 / 纯空白 → **不跳转**，弹 warning：「未配置飞行任务创建页面，无法跳转，请参考上云 API2 前端独立组件说明书添加跳转页面」

### 5.9 外接摄像头验密页 `cameraAuthVerifyUrl`

`CockpitConfig` **顶层字段**。主视频区检测到外接摄像头（EA610 等）未验证时会展示「摄像头未验证」引导页，点击「去验证」读取该字段：

- 配置且去空白后非空 → `window.open` 新标签页打开（**不附加设备 SN 等参数**，需要定位设备请在自有页面内提供选择能力）
- 未配置 / 为空 / 纯空白 → 跳默认设备维护页：`{当前站点}/paasjs-demo/paas-device-manager.html#/?sn={deviceSn}&type=maintenance`

### 5.10 动态更新 API

驾驶舱挂载后可以随时动态更新配置，UI 即时响应：

```javascript
// 运行时推送新配置（与默认配置做 explicit-only 深度合并）
window.FH2.setCockpitConfig({
  modules: {
    mainLive: {
      features: {
        flightControls: { visible: false },   // 动态隐藏飞行操控区（只读模式）
        footerItems: { fts: false, laser: false },   // 单独隐藏 footer 内两项
      },
    },
  },
  layout: { splitRatios: { primary: 75, secondary: 25 } },
})

// 读取最近一次写入的配置（只读快照）
var current = window.FH2.getCockpitConfig()
```

| 方法 | 说明 |
|---|---|
| `FH2.setCockpitConfig(config)` | 运行时推送新配置（explicit-only 深度合并），UI 即时响应 |
| `FH2.getCockpitConfig()` | 读取最近一次写入的配置快照（只读） |

> ⚠️ **explicit-only 合并语义**：只覆盖本次显式提供的字段，**未提供的字段会恢复默认值**。要「持久关闭」某功能，每次 `setCockpitConfig` 都必须带上该字段，不能只在第一次调用里配。

### 5.11 完整示例

```javascript
window.FH2.loadCockpit('cockpit-app-container', {
  gateway_sn: 'GW12345678',
  drone_sn: 'DV12345678',
  map: true,
  cockpitConfig: {
    modules: {
      topBar: {
        features: {
          alertRecord: false,        // 隐藏告警记录入口
          relayTask: false,          // 隐藏任务接力入口
          customButtons: [           // 顶栏右侧自定义按钮
            { id: 'help-center', name: '帮助', tips: '打开帮助中心',
              iconUrl: 'https://cdn.example.com/help.png',
              forwardUrl: 'https://isv.example.com/help' },
            { id: 'notify', name: '通知',
              cb: function () { /* 跳转/弹窗等自有逻辑 */ } },
          ],
        },
      },
      mainLive: {
        features: {
          flightControls: { visible: false },       // 只读模式：隐藏飞行操控
          footerItems: {
            fts: false, laser: false,               // 单独隐藏 FTS、激光打点
          },
        },
      },
      subLive: { features: { assistantLive: false } },   // 隐藏遥控器直播 Tab
      deviceList: { features: { addRemoveDevice: false } }, // 模块开放后生效（只读）
    },
    layout: { splitRatios: { primary: 75, secondary: 25 } },
    waylinePlanUrl: 'https://isv.example.com/wayline',          // 顶层字段
    // cameraAuthVerifyUrl: 'https://isv.example.com/camera-auth', // 顶层字段
  },
})
```

### 5.12 常见问题

| 问题 | 原因与修复 |
|---|---|
| 设了 `visible: false` 模块仍可见 | 模块 ID 拼错（`topBar`/`mainLive`/`subLive`/`map`/`deviceList`，**区分大小写**）；或用了 `setCockpitConfig` 但本次调用没带该字段（explicit-only 合并会恢复默认） |
| `modules.deviceList.visible: true` 仍不显示 | 该模块当前默认隐藏，配 `true` 也无效，等后续版本开放；顶栏入口同理 |
| 关了 `mainLive.features.flightControls` 无效 | 该字段要求 `{ visible: false }` 对象，传布尔 `false` 不生效；`topBar` 才是布尔 |
| 只想隐藏 footer 里某一项（如 FTS） | 用 `modules.mainLive.features.footerItems.fts = false`，不要关整个 `leftToolbar` |
| `footerItems` 配了 `true` 仍看不到 | 最终可见还受组开关（`gimbalTools`/`lightMode`）与设备能力限制 |
| `customButtons` 的 `cb` 用 JSON 传丢失 | `cb` 是函数引用，JSON 序列化会丢弃；只能在 `loadCockpit` 时用代码传 |
| 未配 `waylinePlanUrl` 点航线入口 | 不跳转并弹 warning；补配顶层 `waylinePlanUrl` |
| 未配 `cameraAuthVerifyUrl` 点「去验证」 | 跳到默认 `paas-device-manager.html` 设备维护页（自动带 SN） |
| 配了 🚧 标记的字段会不会报错 | 不会，被 merge 进配置但 UI 未实现；后续版本开放后零改动生效 |

## 六、主题定制（theme）

驾驶舱的主题体系基于一套 **snake_case 语义化设计 token**（约 90 个），支持三种定制方式：

1. **初始化时传入**：`loadCockpit` 的 `theme` 参数
2. **运行时切换**：`FH2.setCockpitTheme()` / `FH2.setCockpitPreset()` / `FH2.resetCockpitTheme()`，即时生效无需重新 `loadCockpit`
3. **可视化调试**：驾驶舱内置主题面板，支持逐个 token 调色并导出 JSON

### theme 参数的两种形态

| 形态 | 类型 | 说明 |
|---|---|---|
| 预设名 | string | 内置预设：`'default'`（默认深色）、`'tech-blue'`（科技蓝）。未知预设名回退到 `'default'` 并 console.warn |
| 扁平 token 对象 | `Record<string, string>` | key 为 token 名（snake_case），值为 CSS 颜色字符串。**支持部分覆盖**：只传需要修改的 token，缺失 key 用默认主题兜底；未知 key 忽略并 warn |

```javascript
// 方式一：使用内置预设
window.FH2.loadCockpit('cockpit-app-container', {
  gateway_sn: 'GW12345678',
  drone_sn: 'DV12345678',
  map: true,
  theme: 'tech-blue',
})

// 方式二：部分覆盖 token（只改品牌色，其余保持默认）
window.FH2.loadCockpit('cockpit-app-container', {
  gateway_sn: 'GW12345678',
  drone_sn: 'DV12345678',
  map: true,
  theme: {
    function_brand_primary_enabled: '#06b6d4',
    function_brand_primary_hover:   '#22d3ee',
    function_brand_primary_pressed: '#0891b2',
  },
})
```

### 运行时主题 API

| 方法 | 说明 |
|---|---|
| `FH2.setCockpitTheme(tokens)` | 通过扁平 token 对象覆盖主题（部分覆盖语义），即时生效 |
| `FH2.setCockpitPreset(preset)` | 切换内置预设，有效值 `'default'` / `'tech-blue'` |
| `FH2.resetCockpitTheme()` | 重置主题至默认预设 |

```javascript
// 运行时把品牌色换成集成商品牌绿
window.FH2.setCockpitTheme({
  function_brand_primary_enabled: '#34d399',
  function_brand_primary_hover:   '#5eead4',
  function_brand_primary_pressed: '#10b981',
})

// 切回内置科技蓝预设
window.FH2.setCockpitPreset('tech-blue')

// 恢复默认
window.FH2.resetCockpitTheme()
```

### Token 分组说明

token 命名规律为 `<分组>_<层级>_<状态>`（如 `bg_primary_hover`、`function_danger_primary_enabled`），完整清单可在驾驶舱主题面板中查看/导出。

| 分组前缀 | 数量 | 控制范围 | 示例 token |
|---|---|---|---|
| `bg_*` | 14 | 各层级背景色（主/次/三级 + hover/pressed/selected 态）、面板与工具栏蒙层 | `bg_primary_default`、`bg_panel_overlay` |
| `border_*` | 8 | 各层级边框色 | `border_primary_default`、`border_secondary_hover` |
| `component_*` | 14 | 控件（按钮/输入框等）各状态填充色 | `component_primary_enabled`、`component_tertiary_hover` |
| `divider_*` | 1 | 分割线 | `divider_primary_default` |
| `function_*` | 36 | 功能色：品牌色（brand）、危险（danger）、成功（success）、警告（warning）及对应半透明变体（opacity） | `function_brand_primary_enabled`、`function_danger_primary_hover` |
| `icon_*` | 6 | 图标色（主/次/三级 + disabled） | `icon_primary_default` |
| `mask_*` | 3 | 遮罩色 | `mask_primary_default` |
| `text_*` | 9 | 文本色（主/次/三级 + disabled + pressed） | `text_primary_default` |

### 常用定制场景速查

| 场景 | 需要覆盖的 token |
|---|---|
| 换品牌主色（按钮、选中态、链接） | `function_brand_primary_enabled` / `_hover` / `_pressed` / `_selected`，必要时加 `function_opacity_brand_*` 半透明变体 |
| 整体换背景基调 | `bg_primary_default`、`bg_secondary_default`、`bg_tertiary_default` 及对应交互态 |
| 调整文本对比度 | `text_primary_default`、`text_secondary_default`、`text_tertiary_default` |

### 内置主题面板（可视化调试）

驾驶舱内置了主题编辑面板，适合在接入阶段可视化调色：

- 面板支持切换内置预设、逐个 token 调色、实时预览
- 调好后可**导出 JSON**（扁平 token 键值对），该 JSON 与 `theme` / `setCockpitTheme` 的入参格式完全一致，可直接固化到集成商代码中随 `loadCockpit` 传入
- 也可从本地 JSON 文件导入主题：读取 JSON 解析为 token 对象后直接调用 `FH2.setCockpitTheme(tokens)` 即可

> **与页面级 CSS 变量的关系**：驾驶舱 token 会同步派生出 `--fh2-*` CSS 变量（如 `--fh2-primary-color`），与宿主页面通过 CSS 覆盖 `--fh2-*` 的旧方案兼容。推荐统一使用 token 方式，由主题引擎处理优先级与 portal（弹窗/下拉）同步。

## 七、完整初始化流程（含 notifyCenter + map 预加载）

### 0. 先正确加载 paas.js（否则 `window.FH2` 永远不出现）

> ⚠️ 驾驶舱依赖 `window.FH2`，而 `window.FH2` 由 paas.js 在**页面解析期或 DOMContentLoaded 之后**注入。**「paas.js 已加载」≠「FH2 就绪」**。动态插入 paas.js 必须同时满足下面两点，缺一即 30s 超时或资源全 404。

**① script 标签必须带 `fh2` 属性**

paas.js 内部靠 `script[hasAttribute("fh2")]` 反推前端服务 base 路径，再据此拼接 `paas-core.<hash>.js`、`Cesium-*/Cesium.js`、`paas.css`。没有该属性时 base 路径为空字符串，上述资源会按**当前页面 origin** 请求（例如集成商页面跑在 `:9090`，就全打到 `:9090/paas-core.*.js`），全部 404。

**② 动态插入后必须补发 `DOMContentLoaded`**

paas.js 自身只在 `document.addEventListener('DOMContentLoaded', ...)` 回调里注入真正的 `paas-core.js`。若 script 是在页面解析完成之后动态插入的（React/Vue 挂载后、按钮点击、异步 `main()` 等），此时 `DOMContentLoaded` 早已触发，监听器永远不会执行 → `paas-core.js` 不会被注入 → `window.FH2` 永远不出现。所以控制台「paas.js 已加载」为真，但 FH2 起不来。

**推荐方式（解析期同步插入，官方 demo 做法）**：在 `<head>` 里解析期执行 `document.write`，此时 `DOMContentLoaded` 尚未触发，天然满足第 ② 点：

```html
<script>
  document.write('<script src="http://[frontHost]/paas.js" fh2><\/script>')
</script>
```

> ⚠️ `document.write` 只能在页面解析期调用；在 `DOMContentLoaded` 之后调用会清空整个文档。运行时（SPA / 路由切换 / 按钮点击）请改用下方的 `loadPaasScript()`。

**动态插入方式（SPA / 独立 HTML 的动态加载）**：加 `fh2` 属性，并在 `onload` 后按需补发事件（与 `skeleton/web` 的 `useFH2.ts` 一致）：

```javascript
function loadPaasScript(src) {
  return new Promise(function (resolve, reject) {
    var s = document.createElement('script')
    s.src = src
    s.setAttribute('fh2', '')                       // ① 必须带 fh2 属性
    s.onload = function () {
      if (document.readyState !== 'loading') {      // ② 解析期已过则补发
        document.dispatchEvent(new Event('DOMContentLoaded'))
      }
      resolve()
    }
    s.onerror = function () { reject(new Error('加载失败: ' + src)) }
    document.head.appendChild(s)
  })
}
```

> 判断依据：`window.FH2` 迟迟不出现时，先看 `<script src=".../paas.js">` 是否带 `fh2`，再看插入时机是否晚于 `DOMContentLoaded`。

> **⚠️ 三个必须正确的关键配置（否则驾驶舱黑屏或闪退）**：
>
> 1. **`hostUrl` 必须指向 FH2 前端服务器**（如 `https://host`，端口 80），**不能**用 `localhost`、`window.location.origin` 或 Vite dev server 地址。qiankun 微应用根据 `hostUrl` 解析所有内部资源路径（子 chunk、CSS、图片），设为 localhost 后嵌套资源全部 404，cockpit 挂载失败（黑屏）。
> 2. **`x-user-token` 必须是合法 JWT**（三段 base64url），**不能**是裸字符串如 `'paas_test'`。驾驶舱微应用内部用此 token 调 FH2 API，裸字符串过不了 JWT 校验，导致组件框架加载但内容全部空白。
> 3. **`auth.headers` 必须包含 `X-User-Token`（JWT）**；平台方可能要求额外附加一个鉴权头（真实接入代码里是可配置的 `sdkAuthKey`/`sdkAuthValue`，`user_id`只是其中一种可能的 key 名，并非硬编码必填——为空则不附加）。是否需要第二个 key、key 名是什么，请以平台方实际要求为准，不要想当然地硬编码 `'user_id'`。

> 下列示例假定 `paas.js` 已按第 0 节正确加载。推荐的 `<head>` 片段（解析期 `document.write`，自带 `fh2`）：
>
> ```html
> <script>
>   document.write('<script src="http://<your-server>/paas.js" fh2><\/script>')
> </script>
> ```
>
> 即便如此，`window.FH2` 也要等 `DOMContentLoaded` 后注入的 `paas-core.js` 执行完才出现，**必须轮询等待后再 `initConfig`**。若用第 0 节的动态 `loadPaasScript()`，同样要等待。

```javascript
// 等待 window.FH2 就绪（paas-core.js 在 DOMContentLoaded 后才注入）
function waitForFH2(timeout) {
  timeout = timeout || 30000
  return new Promise(function (resolve, reject) {
    if (window.FH2) { resolve(); return }
    var start = Date.now()
    var timer = setInterval(function () {
      if (window.FH2) { clearInterval(timer); resolve() }
      else if (Date.now() - start > timeout) {
        clearInterval(timer)
        reject(new Error('window.FH2 未就绪：请检查 paas.js 是否带 fh2 属性、是否可访问'))
      }
    }, 100)
  })
}

window.addEventListener('load', async function () {
  // 必须先等待 paas.js 注入的 paas-core.js 执行完，window.FH2 才存在
  await waitForFH2(30000)

  // 0. 在 init 之前把 token 写入 localStorage，让下方 auth.headers 闭包能读到
  localStorage.setItem('x-user-token', 'your-jwt-token')

  // 1. 初始化 FH2 基础配置（serverUrl / wssUrl / hostUrl 三项地址）
  window.FH2.initConfig({
    serverUrl: 'http://<your-server>:30812',
    wssUrl:    'ws://<your-server>:30812/openapi/v0.9/notification/ws/v1/notifications',
    hostUrl:   'http://<your-server>',
  })

  // 2. auth 对象（authKeys + 函数式 headers 闭包）
  // 第二个 key（示例用 'user_id'）是否需要、key 名是什么，以平台方实际要求为准；
  // 真实接入代码中对应 cfg.sdkAuthKey / cfg.sdkAuthValue，可配置、可为空（为空则不附加）
  var auth = {
    authKeys: ['X-User-Token'],
    headers: function () {
      return { 'X-User-Token': localStorage.getItem('x-user-token') || '' }
      // 如平台方要求附加额外鉴权头（key 名以实际要求为准，不要凭印象写 'user_id'），在此一并返回并加进 authKeys
    },
  }

  // 3. 初始化推送中心（传 auth，FH2 内部缓存为默认 auth）
  window.FH2.initNotifyCenter(
    'ws://<your-server>:30812/openapi/v0.9/notification/ws/v1/notifications',
    auth,
  )

  // 4. 加载地图。第 3 个参数为地图推送 ws 地址（独立于 initNotifyCenter），
  //    不传则地图不建立推送订阅（设备位置等地图元素不会实时更新）
  window.FH2.loadMap(
    'http://<your-server>:30812',
    auth,
    'ws://<your-server>:30812/openapi/v0.9/notification/ws/v1/notifications',
  )

  // 5. 加载驾驶舱：支持传入 cockpitConfig（模块显隐配置）和 theme（主题定制）
  // loadCockpit 返回 void，不要接收/使用返回值
  window.FH2.loadCockpit('cockpit-app-container', {
    gateway_sn: 'YOUR_GATEWAY_SN',
    drone_sn:   'YOUR_DRONE_SN',
    map: true,
    cockpitConfig: {
      modules: {
        topBar: {
          features: {
            wayline: true,
            customButtons: [
              {
                id: 'doc',
                name: '文档',
                tips: '打开集成商文档站',
                forwardUrl: 'https://isv.example.com/docs',
              },
            ],
          },
        },
      },
      waylinePlanUrl: 'https://isv.example.com/wayline',
    },
    // theme: 'tech-blue',   // 可选：主题定制
  })
})
```

### initConfig 字段说明

| 字段 | 类型 | 说明 |
|---|---|---|
| `serverUrl` | string | 后端网关地址（如 `http://host:30812`） |
| `wssUrl` | string | WebSocket 通知中心地址 |
| `hostUrl` | string | 前端静态资源地址（如 `http://host`） |

### loadMap 参数说明

```typescript
FH2.loadMap(serverUrl: string, auth: IAuth, wssUrl?: string): void
```

| 参数 | 类型 | 必需 | 说明 |
|---|---|---|---|
| `serverUrl` | string | Y | 后端网关地址 |
| `auth` | IAuth | Y | 鉴权配置对象 |
| `wssUrl` | string | N | 地图推送 ws 地址（第 3 个参数）。传入后地图会建立独立的推送订阅，设备位置等地图元素实时更新；不传则不建立推送订阅 |

## 八、卸载

```typescript
destroyCockpit(isEffect?: boolean): void
```

> ⚠️ **返回值是 `void`，不是 `Promise<boolean>`**——`fh2.d.ts` 与真实接入代码（`CockpitView.vue` 里 `window.FH2?.destroyCockpit()`）都是同步调用，不要写 `.then()/.catch()`。另外参数名实际是 **`isEffect`**，不是 `self`；真实代码只调用过无参数形式（等价于默认卸载驾驶舱+地图+项目视图），`isEffect: true` 的"仅卸载驾驶舱保留地图"语义来自本文档既有描述，未能在 `fh2.d.ts`（无 doc 注释）或 skeleton/web 的真实调用中找到直接验证，使用前建议向平台方确认该参数的准确语义。

| `isEffect` 取值 | 行为（**未在真实代码中验证，待平台方确认**） |
|---|---|
| `false`（默认） | 卸载驾驶舱 + 地图 + 项目视图 |
| `true` | 仅卸载驾驶舱应用，保留地图和项目视图（适用于切机场不切页面） |

```javascript
window.FH2.destroyCockpit()

// 仅卸载驾驶舱本身（语义待确认，见上）
window.FH2.destroyCockpit(true)
```

## 九、参考示例

| 示例 | 说明 |
|---|---|
| `paasjs-demo/cockpit.html` | 驾驶舱完整 Demo —— 含 DOM 骨架与样式、SN 输入弹窗、`cockpitConfig` 在线编辑面板（JSON 编辑器 + 字段标注）、主题面板 / 导入主题 JSON、`setCockpitConfig` 动态更新演示 |

## 十、常见问题

### Q1：进入驾驶舱后视频不显示
检查：
1. `gateway_sn` 和 `drone_sn` 是否正确（去设备管理页确认）
2. 无人机是否已和基站建联（红/黄/绿状态指示灯）
3. `wssUrl` 是否能连通（DevTools Network -> WS 看连接状态）

### Q2：地图区域空白
1. `#map-app-global` 容器是否存在且有高度
2. 是否提前调了 `FH2.loadMap()`（驾驶舱依赖 map 上下文）
3. WebGL 是否被禁用（驾驶舱用 Cesium，依赖 WebGL）
4. `loadMap` 第 3 个参数（wssUrl）是否正确 —— 不传则地图元素不实时更新

### Q3：从驾驶舱切其他页面后地图残留
切页面前必须调用 `window.FH2.destroyCockpit()`（同步调用，不传参数即默认行为，清地图+项目视图；不要写 `await`，`destroyCockpit` 返回 `void`）。

### Q4：cockpitConfig 动态更新后 UI 未响应
- `setCockpitConfig` 采用 explicit-only 深度合并语义 —— 只有本次显式传入的字段才生效，**未传入的字段会恢复默认值**；要持久关闭某功能，每次调用都必须带上该字段（详见 5.10）
- `customButtons` 的 `cb` 回调是函数，无法通过 JSON 序列化传递；需要回调的按钮必须在 `loadCockpit` 时通过代码传入

### Q5：主题 token 传入后部分颜色没变化
- 确认 token 名拼写正确（snake_case），未知 key 会被忽略（控制台有 warn）
- `function_*` 系列包含 opacity 半透明变体，修改品牌色时可能需要同时覆盖 `function_opacity_brand_*`
- 优先使用内置主题面板可视化调色 + 导出 JSON，避免手写遗漏

### Q6：点击进入驾驶舱后页面"闪退"（被跳转走）

**根因**：`loadCockpit` 触发 qiankun 加载驾驶舱微应用时，微应用内部可能执行 `window.location` 全页面跳转（而非 pushState），导致宿主 SPA 被卸载。这不是 bug，而是在非 FH2 门户宿主页面中集成驾驶舱时的已知行为。

**修复**：在 `loadCockpit` 调用前安装 `beforeunload` 事件守卫，用户在弹出的"离开此页面"对话框中点击"留下/取消"后，微应用继续在当前页渲染。`cockpit:mounted` 事件触发后移除守卫：

```javascript
// 安装守卫
function onBeforeUnload(e) { e.preventDefault() }
window.addEventListener('beforeunload', onBeforeUnload)

// 加载驾驶舱
window.FH2.loadCockpit('cockpit-app-container', { gateway_sn, drone_sn })

// cockpit:mounted 后移除守卫
window.FH2.subscribe('cockpit:mounted', function () {
  window.removeEventListener('beforeunload', onBeforeUnload)
})

// 兜底：15 秒后移除（防止事件未触发时守卫残留）
setTimeout(function () {
  window.removeEventListener('beforeunload', onBeforeUnload)
}, 15000)
```

> **注意**：此问题仅在集成商宿主页面（非 FH2 门户）中出现。FH2 门户本身已处理此跳转。确保 `hostUrl` 指向 FH2 前端服务器可减少跳转概率，但 `beforeunload` 守卫仍建议保留作为安全网。

### Q7：驾驶舱主题/配色不对（FH2 CSS 变量未生效）

**根因**：驾驶舱依赖宿主页面 `<body>` 上的 `set-change-color` class 来注入 `--fh2-*` CSS 自定义属性。

**修复**：进入驾驶舱页面时在 `<body>` 上添加 `set-change-color` class，并设置 FH2 主题 CSS 变量：

```css
body.set-change-color {
  --fh2-basic-bg-color: #111d33;
  --fh2-sub-bg-color: #152238;
  --fh2-primary-color: #3b82f6;
  --fh2-primary-hover-color: #3b82f6;
  --fh2-primary-focus-color: #3b82f6;
  --fh2-primary-disabled-color: #1e3a5f;
  --fh2-list-primary-active-color: rgba(59,130,246,.4);
  --fh2-list-primary-hover-color: rgba(59,130,246,.3);
  --fh2-sub-primary-color: #111d33;
  --fh2-sub-primary-hover-color: #1a2d4a;
  --fh2-model-content-bg-color: #0a1628;
  --fh2-input-highlight-color: #070f1e;
  --fh2-input-border-color: #334155;
  background: #0a1628 !important;
  color: #e2e8f0;
}
```

### Q8：驾驶舱黑屏（加载动画结束后空白）

按优先级排查：

1. **`hostUrl` 是否指向 FH2 前端服务器？** — 最常见原因。设为 `localhost` 或 Vite dev server 地址会导致微应用资源全部 404。必须是 FH2 前端地址（端口 80）。
2. **`x-user-token` 是否是合法 JWT？** — 裸字符串如 `'paas_test'` 过不了 JWT 校验，微应用内部 API 全部静默失败。
3. **`auth.headers` 是否包含 `X-User-Token`？第二个鉴权头（如有）key 名是否与平台方要求一致？** — 第二个 key 并非硬编码必须叫 `user_id`，是否需要、叫什么名以平台方实际要求为准；配错或漏配会导致部分接口鉴权不通过。
4. **`#cockpit-app-container` 是否有高度？** — 容器无高度则内容塌陷不可见。
5. **是否调了 `loadMap` 和 `initNotifyCenter`？** — 驾驶舱依赖 map 上下文和推送中心。

### Q9：控制台显示「paas.js 已加载」，但等待 `window.FH2` 30 秒超时

**根因**：paas.js 加载成功 ≠ FH2 就绪。`paas.js` 只是一个 loader，真正的 `paas-core.js` 由它在 `DOMContentLoaded` 回调里注入。常见两个原因：

1. **动态插入的 script 没带 `fh2` 属性** —— paas.js 反推不出 base 路径，`paas-core.*.js` / `Cesium-*` / `paas.css` 按当前页面 origin 请求，全部 404。
2. **插入时机晚于 `DOMContentLoaded`** —— 监听器永不执行，`paas-core.js` 不会被注入，`window.FH2` 永远不出现。

**修复**：见第七节「0. 先正确加载 paas.js」—— 解析期 `document.write` 带 `fh2`，或动态插入时 `setAttribute('fh2','')` + `readyState !== 'loading'` 时手动 dispatch `DOMContentLoaded`。

**快速自检**（DevTools）：
- Network 面板看是否有 `paas-core.*.js` 请求；若 404 且路径指向当前页面 origin → 缺 `fh2` 属性
- Elements 面板看 `<script src=".../paas.js">` 是否有 `fh2` attribute
- 若 `paas.js` 与 `fh2` 都正常，再看它是否在 `DOMContentLoaded` 之后才插入
