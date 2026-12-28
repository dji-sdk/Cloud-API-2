# fov-demo-web

Vue 3 + Cesium + WHEP 前端，作为 skeleton 的独立子应用，同源部署在 `/fov-demo/`。

## 启动

```bash
npm ci
npm run dev
```

浏览器访问 `http://localhost:5173/fov-demo/`（通过 skeleton web 的 dev server 代理到本应用的 5174 端口），以保证与 skeleton 共享登录态。

- `/pf-devkit` 代理到 skeleton 后端 `http://localhost:8080`
- `/oryx` 代理到本机 Oryx `:12022`（WHEP 播放）
- 未登录时跳转 skeleton `/login?redirect=/fov-demo/`

## 构建

```bash
npm run typecheck
npm test
npm run build
```

生产构建产物由 `skeleton/web/Dockerfile` 拷贝到 skeleton UI 的 `/fov-demo/`。

## 操控

- **杆量**：WASD 平移，R/F 升降，Q/E 偏航；需先连接 DRC
- **云台拖拽**：直播画面上按住拖动（需 DRC + 已开直播）
- **云台**：底部复位按钮（回中/向下/偏航回中/俯仰向下），需 DRC
- 操作流程：选设备 → ①连接 WS → ②开启直播 → ③连接 DRC

### Cesium Ion

复制 `.env.example` 为 `.env.local`，填入 `VITE_CESIUM_ION_TOKEN`。修改后需重启 `npm run dev`。

## 说明

- 布局与交互继承自 `../docs/fov-demo/prototype/index.html`
- 直播 WHEP 依赖 Oryx；未启动时设备/OSD/地图仍可用，日志会提示 WHEP 失败
- 模块整体说明见 `../docs/fov-demo/README.md`
