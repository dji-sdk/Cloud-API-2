/**
 * Copyright 2025-2026 DJI. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import type { FH2InitConfig } from '@/types/fh2'
import { useFH2Config } from './useFH2Config'
import { formatPaasResourceErrorMessage } from '@/utils/paasMessages'

/** FH2 地图微应用的挂载容器 id，与 `FH2.loadMap` 的挂载点一致。 */
const FH2_MAP_CONTAINER_ID = 'map-app-global'

/** 模块级单例：保证 paas.js 只加载一次，window.FH2 只初始化一次。 */
let _loadPromise: Promise<void> | null = null
let _isInitialized = false
/** FH2 自带地图微应用是否已起图，保证 loadMap 只调用一次。 */
let _isMapLoaded = false
/** 共享在途起图 Promise，避免等待异步挂载时重复 loadMap。 */
let _mapLoadPromise: Promise<void> | null = null

import { buildSdkAuth } from '@/utils/sdkAuth'

/**
 * paas.js 加载完成后 window.FH2 由其内部异步注册，轮询等待就绪。
 * paas.js 监听 DOMContentLoaded 来触发注册；SPA 中需手动 re-dispatch。
 */
function waitForFH2(timeout = 30000, paasUrl?: string): Promise<void> {
  return new Promise((resolve, reject) => {
    if (window.FH2) { resolve(); return }
    const start = Date.now()
    const check = setInterval(() => {
      if (window.FH2) {
        clearInterval(check)
        resolve()
      } else if (Date.now() - start > timeout) {
        clearInterval(check)
        reject(new Error(
          `底座 SDK 初始化超时：paas.js 已加载，但 ${timeout / 1000} 秒内 window.FH2 仍未就绪。\n`
          + `资源地址：${paasUrl ?? '未知'}\n`
          + '请确认该地址打开的页面能正常加载（未跳转登录页、无证书错误），然后刷新重试。',
        ))
      }
    }, 100)
  })
}

/**
 * 动态加载 paas.js（走 FH2 Web 门户 80 端口，不是 API 的 30812 端口）。
 * 幂等：已在加载中时直接返回同一 Promise；超时后重试也不会重复插入 script 标签。
 */
function loadPaasScript(address: string): Promise<void> {
  if (_loadPromise) return _loadPromise
  _loadPromise = new Promise((resolve, reject) => {
    if (window.FH2) { resolve(); return }
    const paasUrl = `${address}/paas.js`

    // 防止超时 reject 后再次调用时重复插入 script 标签
    const existing = document.querySelector(`script[src="${paasUrl}"]`)
    if (existing) {
      // script 已存在但 FH2 未就绪 → 只需等待（可能上一次超时后 FH2 仍在初始化）
      waitForFH2(30000, paasUrl).then(resolve).catch((err) => {
        _loadPromise = null
        reject(err)
      })
      return
    }

    const script = document.createElement('script')
    script.src = paasUrl
    script.setAttribute('fh2', '')
    script.onload = () => {
      if (document.readyState !== 'loading') {
        document.dispatchEvent(new Event('DOMContentLoaded'))
      }
      waitForFH2(30000, paasUrl).then(resolve).catch((err) => {
        _loadPromise = null
        reject(err)
      })
    }
    script.onerror = () => {
      _loadPromise = null
      reject(new Error(formatPaasResourceErrorMessage('底座 SDK（paas.js）', paasUrl)))
    }
    document.head.appendChild(script)
  })
  return _loadPromise
}

/**
 * 确保 FH2 SDK（paas.js 模式）已初始化。
 *
 * <p>只做「加载 paas.js + initConfig + initNotifyCenter」，**不起 FH2 自带地图**。
 * 需要 FH2 地图微应用（座舱 / 设备窗口等）的页面另外调用 {@link ensureFH2Map}。
 *
 * <p>为什么拆开：航线编辑器、航线回放这类 SDK 自带 Cesium 地图（internal 模式），
 * 挂载容器同为 `#map-app-global`、地图作用域同为 `global`。若在这些页面顺带调用
 * `FH2.loadMap()`，两个地图实例会争抢同一容器与作用域，后到者顶掉先到者：
 * 刷新页面（SDK 资源命中缓存、编辑器起图只需 ~90ms，而 FH2 起图要等地图配置
 * 接口）时 FH2 地图后到，编辑器的 Cesium canvas 被摘出 DOM、尺寸归零，
 * `Camera.getPickRay()` 返回 undefined，`setCameraAttribute → setView` 抛
 * TypeError 且无人 catch，地图操作组件注册随之中断 —— 表现为刷新后
 * `#add-route` 加点按钮消失，返回列表重进才恢复（重进时 FH2 已初始化，
 * 不会再起第二个地图）。
 *
 * <p>多次调用安全：第一次真正执行，后续直接返回。
 */
export async function ensureFH2Init(): Promise<void> {
  if (_isInitialized && window.FH2) return

  const cfg = useFH2Config()

  // paas.js 由 FH2 Web 门户（80 端口）提供，address 不含端口
  await loadPaasScript(cfg.address)

  if (!_isInitialized) {
    const initConfig: FH2InitConfig = {
      serverUrl:    cfg.baseUrl,
      wssUrl:       cfg.wssUrl,
      hostUrl:      cfg.address,
      prjId:        cfg.prjId,
    }

    window.FH2.initConfig(initConfig)
    window.FH2.initNotifyCenter(cfg.wssUrl, buildSdkAuth(cfg.sdkAuthKey, cfg.sdkAuthValue))

    _isInitialized = true
  }
}

/**
 * 确保 FH2 自带地图微应用已起图（`#map-app-global` 由 FH2 接管）。
 *
 * <p>仅限依赖 FH2 地图的页面调用（座舱 CockpitView、设备窗口 DeviceWindowView）。
 * 自带地图的 SDK（WaylineEditor / FlyDataReplay）**不要**调用，见
 * {@link ensureFH2Init} 的说明。
 *
 * <p>路由页面通过 `useFH2MapLifecycle` 将本方法与 SDK 加载/销毁串行执行，
 * 避免跨路由复用正在销毁的地图。本方法本身仅负责幂等起图。
 * <p>多次调用安全：地图只会起一次。地图被 SDK 销毁后须调用
 * {@link releaseFH2Map} 复位，否则本方法会错误地认为地图仍在，跳过重新起图。
 */
export async function ensureFH2Map(): Promise<void> {
  await ensureFH2Init()

  if (_isMapLoaded) return

  if (!_mapLoadPromise) {
    const cfg = useFH2Config()
    _mapLoadPromise = (async () => {
      // 新版 SDK 的 loadMap 返回挂载完成 Promise；成功后才能标记已起图。
      await window.FH2.loadMap(cfg.baseUrl, buildSdkAuth(cfg.sdkAuthKey, cfg.sdkAuthValue), cfg.wssUrl)
      _isMapLoaded = true
    })().finally(() => {
      _mapLoadPromise = null
    })
  }
  await _mapLoadPromise
}

/**
 * 标记 FH2 地图已被 SDK 销毁，复位「地图是否已起」的内部状态。
 *
 * <p>`destroyCockpit()` / `destroyDeviceWindow()` 不带参数调用时，SDK 会一并销毁
 * 地图与 project-app，但本模块的 `_isMapLoaded` 仍是 `true`。此后
 * {@link ensureFH2Map} 会直接 return，`loadCockpit` / `loadDeviceWindow` 就挂在
 * 一个已被销毁的地图上求值 —— 这是 `map instance is null` 类报错的成因之一。
 *
 * <p>调用时机：凡是调用了「无参数（销毁地图）」形式的 `destroyCockpit` /
 * `destroyDeviceWindow` 之后都必须调用本方法；只销毁浮层、保留地图的场景
 * （如 `destroyDeviceWindow(true)`）不要调用，否则会重复起图。
 */
export function releaseFH2Map(): void {
  _isMapLoaded = false
}

/**
 * 判断 FH2 地图是否仍挂在挂载容器上。
 *
 * @return 容器存在且仍有子元素时返回 true
 */
function isFH2MapRendered(): boolean {
  const container = document.getElementById(FH2_MAP_CONTAINER_ID)
  return container !== null && container.childElementCount > 0
}

/**
 * 按地图挂载容器的实际情况对账「地图是否已起」。
 *
 * <p>适用场景：SDK 内部卸载钩子（如 V1.1.0 驾驶舱 bundle 引用未声明的
 * `monitorWindowChange`）可能在销毁地图<b>之前</b>抛错。此时调用方既不能认定地图
 * 已销毁，也不能认定地图仍存活 —— 无条件 {@link releaseFH2Map} 会让下一次
 * `ensureFH2Map()` 重复 `loadMap`，同一容器出现两个地图实例。
 *
 * <p>因此以挂载容器 `#map-app-global` 是否还有渲染产物为准：容器已被清空才复位状态，
 * 仍挂在容器上的地图继续复用。
 */
export function releaseFH2MapIfDetached(): void {
  if (!isFH2MapRendered()) {
    releaseFH2Map()
  }
}

/** 重置初始化状态（供测试使用）。 */
export function resetFH2State(): void {
  _loadPromise = null
  _isInitialized = false
  _isMapLoaded = false
  _mapLoadPromise = null
}
