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
 * 驾驶舱（uranus-cockpit-app）卸载阶段兼容桩。
 *
 * <p><b>背景</b>：FH2 私有化 V1.1.0 的驾驶舱 bundle（`index.*.js`）在卸载钩子里执行
 * `document.removeEventListener("visibilitychange", monitorWindowChange)`，但该标识符
 * 在整个 bundle 中从未声明。卸载时抛 `ReferenceError`，中断驾驶舱 teardown，
 * 外层 SDK 报 `cockpit unmount failed`，并留下半销毁状态引发后续
 * `cockpit instance does not exist` 级联错误。复现路径：驾驶舱 → 返回上级 → 重进。
 *
 * <p><b>为什么桩是安全的</b>：该标识符从未被真正注册为监听器，因此用一个空函数
 * 补上 `removeEventListener` 的第二个实参只是空操作，不会误删其他监听器。
 * 注入后驾驶舱卸载可正常走完。
 *
 * <p><b>移除时机</b>：平台侧修复（补声明或删掉残留调用）后，直接删除本文件与
 * {@link installCockpitCompatStubs} 的调用点即可，无其他耦合。
 */

/**
 * 驾驶舱卸载钩子中引用的未声明标识符。
 *
 * <p>单独提为常量，避免在多头文件里出现魔法字符串。
 */
const MONITOR_WINDOW_CHANGE = 'monitorWindowChange'

/** 兼容桩是否已注入，避免重复定义导致属性被覆盖。 */
let _installed = false

/**
 * 向 window 注入驾驶舱卸载所需的空函数桩。多次调用安全。
 *
 * <p>必须在 `FH2.loadCockpit()` **之前**调用：桩的消费点在卸载阶段，
 * 但只有加载前注入才能保证卸载时必然存在。
 */
export function installCockpitCompatStubs(): void {
  if (_installed) {
    return
  }

  const target = window as unknown as Record<string, unknown>
  // 已存在真实实现时不覆盖（例如平台侧已修复并挂载了同名函数）
  if (typeof target[MONITOR_WINDOW_CHANGE] !== 'function') {
    target[MONITOR_WINDOW_CHANGE] = function noopMonitorWindowChange(): void {
      // 桩函数：仅用于满足卸载钩子对该标识符的引用，无实际逻辑
    }
  }

  _installed = true
}

/** 重置注入状态（供测试使用）。 */
export function resetCockpitCompatStubs(): void {
  _installed = false
  delete (window as unknown as Record<string, unknown>)[MONITOR_WINDOW_CHANGE]
}