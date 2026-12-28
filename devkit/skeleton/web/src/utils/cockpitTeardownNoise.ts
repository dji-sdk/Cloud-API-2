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

/**
 * 驾驶舱卸载阶段的已知噪音过滤。
 *
 * <p><b>背景</b>：FH2 私有化 V1.1.0 的驾驶舱 bundle 在 teardown 时不会取消挂起的
 * 订阅、Promise 与 `requestVideoFrameCallback`，它们会在组件销毁后继续求值：
 *
 * - 地图实例已置 null，回调仍访问 → `map instance is null` 刷屏（约 58 条/次，问题单 #4）
 * - 视频 autoplay 竞态的 `AbortError: The play() request was interrupted by a call to
 *   pause()` 未 catch（问题单 #7）
 *
 * 这些 unhandled rejection 不影响功能，但会淹没有效日志。
 *
 * <p><b>策略</b>：只在「驾驶舱卸载后的短窗口内」生效，且<b>只过滤签名明确的已知噪音</b>；
 * 未命中的 rejection 一律不干预（不 preventDefault、不改日志级别），
 * 避免把真实错误一起吞掉。
 *
 * <p><b>移除时机</b>：平台侧修复 teardown 清理逻辑后，删除本文件与调用点即可。
 */

/** 已知噪音的签名片段（大小写敏感，取自实际报错文案）。 */
const KNOWN_NOISE_SIGNATURES = [
  // #4：地图实例在 teardown 时置 null，挂起回调仍访问
  'map instance is null',
  // #7：autoplay 与 pause 竞态
  'The play() request was interrupted',
  'AbortError',
]

/** 过滤窗口默认时长（毫秒）：覆盖 teardown 后仍在飞的几十个 Promise。 */
const DEFAULT_WINDOW_MS = 5000

/** 过滤窗口计时器。 */
let _timer: ReturnType<typeof setTimeout> | null = null

/** 当前是否已注册监听。 */
let _handler: ((event: PromiseRejectionEvent) => void) | null = null

/**
 * 判断 rejection 是否属于已知噪音。
 *
 * @param reason rejection 的 reason 值，可能是 Error、字符串或任意对象
 * @return 命中已知噪音返回 true
 */
function isKnownNoise(reason: unknown): boolean {
  const text = reason instanceof Error
    ? `${reason.name} ${reason.message}`
    : String(reason)

  return KNOWN_NOISE_SIGNATURES.some((signature) => text.includes(signature))
}

/**
 * 开启卸载噪音过滤窗口。重复调用会重置计时。
 *
 * <p>调用时机：驾驶舱/设备小窗调用「销毁地图」形式卸载之<b>后</b>立即调用。
 * 窗口结束后自动移除监听，不留常驻钩子。
 *
 * @param windowMs 过滤窗口时长，默认 {@link DEFAULT_WINDOW_MS}
 */
export function suppressCockpitTeardownNoise(windowMs: number = DEFAULT_WINDOW_MS): void {
  stopCockpitTeardownNoise()

  _handler = (event: PromiseRejectionEvent): void => {
    if (!isKnownNoise(event.reason)) {
      // 非已知噪音一律放行，保留默认的 unhandled rejection 行为
      return
    }
    event.preventDefault()
  }

  window.addEventListener('unhandledrejection', _handler)

  _timer = setTimeout(() => {
    stopCockpitTeardownNoise()
  }, windowMs)
}

/** 立即停止过滤并清理监听（供测试与卸载使用）。 */
export function stopCockpitTeardownNoise(): void {
  if (_timer !== null) {
    clearTimeout(_timer)
    _timer = null
  }
  if (_handler !== null) {
    window.removeEventListener('unhandledrejection', _handler)
    _handler = null
  }
}