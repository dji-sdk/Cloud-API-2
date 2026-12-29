# cloudapi2-map-frontend — 地图前端组件（MapView）接入助手

帮集成商开发者在 Vue 3 / 独立 HTML 项目中正确接入 DJI Cloud API 2 **独立地图 SDK `MapView`**：
加载 Cesium 与地图 SDK 资源、初始化三维地图、按需装配插件，并避开资源顺序、容器尺寸、事件注册时机等接入坑。

> 官方文档：<https://developer.dji.com/doc/cloud-api-2-tutorial/cn/frontend/map.html>

## 能力

| 能力 | 说明 |
|------|------|
| **独立地图底座** | `window.MapView` + Cesium，不依赖 `paas.js`，可嵌入任意页面 |
| **初始化配置** | `api.baseUrl` / `api.auth` / `api.ws`、`container`、`env.cesiumBaseUrl`、`plugins` |
| **涂鸦标注** | `doodle` 插件：点、线、面、圆等地图元素的绘制与编辑 |
| **自定义飞行区** | `flightArea` 插件：限飞区 / 作业区 / 禁降区绘制、校验与图层显示 |
| **模型与拓扑** | `model` 模型图层、`topo` 设备拓扑连线 |
| **事件与生命周期** | `ready` / `error`、错误码 6003、`recenter` / `load` / `destroy` |
| **Vue 3 集成** | skeleton/web 风格的动态资源加载、UMD 挂载、卸载销毁 |

## 安装

推荐通过 `cloudapi2@dji` Plugin 一键安装全套 Skill（见 [skills/README.md](../README.md#安装方式)）。

单独安装本 Skill：

```bash
git clone https://github.com/dji-sdk/Cloud-API-2.git
cd Cloud-API-2/devkit

# Claude Code
cp -r skills/cloudapi2-map-frontend ~/.claude/skills/

# Cursor
cp -r skills/cloudapi2-map-frontend .cursor/skills/

# GitHub Copilot
cp -r skills/cloudapi2-map-frontend .github/skills/
```

## 触发词

- MapView、地图组件、地图 SDK、map-sdk/index.js、map-container、IMapViewOptions
- 地图初始化、地图容器、三维地图、Cesium 地图、cesiumBaseUrl
- 地图插件、plugins.doodle、plugins.flightArea、plugins.model、plugins.topo
- recenter（镜头定位）、view.load()、view.destroy()、ready、error、6003、地图初始化失败
- 自定义飞行区绘制、限飞区绘制、作业区绘制、禁降区绘制

## 不触发

- `FH2.loadMap` 地图微应用、`paas.js`、驾驶舱、设备小窗、航线/回放组件 → `cloudapi2-frontend-component`
- Java SDK 的 `SafetyServiceModule` / `ElementModule`、飞行区下发同步 → `cloudapi2-map`
- 报错定位 / 错误码排查 → `cloudapi2-troubleshooting`

## 目录结构

```
cloudapi2-map-frontend/
├── SKILL.md                      # 触发条件、核心规则、决策树路由、反幻觉
├── README.md                     # 本文件
├── constraints.yaml              # 领域编码约束（继承 _shared/constraints-common.yaml）
├── references/
│   ├── quickstart.md             # 资源引入、容器、初始化、完整示例
│   ├── options.md                # IMapViewOptions、常用方法、事件、错误码
│   ├── plugins.md                # doodle / flightArea / model / topo
│   ├── flight-area.md            # 飞行区类型、校验、CRUD、生效规则
│   ├── integration-vue.md        # Vue 3 集成模式
│   └── troubleshooting.md        # 接入常见坑与排障
├── snippets/
│   ├── standalone-html.html      # 独立 HTML 最小可用示例
│   └── map-view.vue              # Vue 3 组件封装示例
└── eval/
    ├── routing.yaml              # 触发/不触发边界测试
    ├── param.yaml                # 参数/配置正确性测试
    ├── quality.yaml              # 输出质量测试
    └── trajectory.yaml           # 多步骤接入流程测试
```
