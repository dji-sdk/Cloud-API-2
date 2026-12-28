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

import { formatPaasResourceErrorMessage } from './paasMessages'

/**
 * 向 <head> 动态注入 CSS link 标签（幂等：同 href 不重复注入）。
 */
export function injectLink(href: string): void {
  if (document.querySelector(`link[href="${href}"]`)) {
    return
  }
  const link = document.createElement('link')
  link.rel  = 'stylesheet'
  link.href = href
  document.head.appendChild(link)
}

/**
 * 移除 <head> 中 href 包含指定片段的 CSS link 标签。
 *
 * 用于页面卸载时回收 SDK 注入的样式，避免全局样式残留污染其他 SDK 页面。
 *
 * @param hrefPart href 中需包含的片段，如 `/paasjs-demo/device-manager-sdk/`
 * @return 被移除 link 的 href 列表（供调用方日后按需恢复）
 */
export function removeInjectedLinks(hrefPart: string): string[] {
  const links = Array.from(document.querySelectorAll<HTMLLinkElement>('link[rel="stylesheet"]'))
  const removed: string[] = []
  for (const link of links) {
    if (link.href.includes(hrefPart)) {
      removed.push(link.href)
      link.remove()
    }
  }
  return removed
}

/**
 * 移除元素上以指定前缀开头的 class。
 *
 * 背景：设备管理 SDK 把主题类（udm-theme-light）挂在 body 上，离开页面后不会清理。
 *
 * @param el 目标元素
 * @param prefix class 前缀，如 `udm-theme-`
 * @return 被移除的 class 列表（供调用方日后按需恢复）
 */
export function removeClassesByPrefix(el: HTMLElement, prefix: string): string[] {
  const stale = Array.from(el.classList).filter((name) => name.startsWith(prefix))
  if (stale.length > 0) {
    el.classList.remove(...stale)
  }
  return stale
}

/**
 * 移除元素 inline style 上以指定前缀开头的 CSS 自定义属性（--xxx）。
 *
 * 背景：设备管理 SDK 通过 JS 把主题变量直接写在 html/body 的 inline style 上
 * （body 上有 --udm-* 与 --fh2-*，html 上有 --udm-*），不随页面卸载消失。
 * 航线编辑器的深色弹窗挂载在 body 下并使用同名 --fh2-* 变量，
 * body 上残留的浅色值优先于 html 上继承的深色值，导致弹窗整块变白。
 *
 * @param el 目标元素
 * @param prefixes 变量名前缀列表，如 `['--udm-', '--fh2-']`
 * @return 被移除的变量（name → value），供调用方日后按需恢复
 */
export function removeInlineCssVars(
  el: HTMLElement,
  prefixes: readonly string[],
): Record<string, string> {
  const removed: Record<string, string> = {}
  for (let i = 0; i < el.style.length; i += 1) {
    const name = el.style[i]
    if (prefixes.some((prefix) => name.startsWith(prefix))) {
      removed[name] = el.style.getPropertyValue(name)
    }
  }
  for (const name of Object.keys(removed)) {
    el.style.removeProperty(name)
  }
  return removed
}

/**
 * 向 <head> 动态注入 script 标签并等待加载完成（幂等：同 src 不重复注入）。
 */
export function injectScript(src: string): Promise<void> {
  const existing = document.querySelector(`script[src="${src}"]`)
  if (existing) {
    return Promise.resolve()
  }
  return new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src    = src
    script.onload  = () => resolve()
    script.onerror = () => reject(new Error(formatPaasResourceErrorMessage('脚本', src)))
    document.head.appendChild(script)
  })
}

/**
 * 注入 UMD 格式的 SDK 脚本，确保其导出挂载到 window 全局。
 *
 * 背景：Vite 开发环境可能存在 `module` / `exports` 全局变量（HMR client 引入），
 * 导致 UMD 包走 CommonJS 分支而非 window 分支。此函数在注入前临时屏蔽这些变量，
 * 加载完毕后恢复，从而强制 UMD 包挂载到 `window[globalName]`。
 */
export function injectScriptUMD(src: string, globalName: string): Promise<void> {
  const existing = document.querySelector(`script[src="${src}"]`)
  if (existing) {
    return Promise.resolve()
  }

  // 暂存可能干扰 UMD 检测的全局变量
  // 断言原因：需要 delete window.module 等动态属性，TS 的 Window 接口不允许 delete 操作
  const win = window as Record<string, unknown>
  const savedModule  = win.module
  const savedExports = win.exports
  const savedDefine  = win.define

  // 临时屏蔽，使 UMD 走 `e.GlobalName = factory()` 分支
  delete win.module
  delete win.exports
  delete win.define

  return new Promise<void>((resolve, reject) => {
    const script = document.createElement('script')
    script.src = src
    script.onload = () => {
      // 恢复之前的全局变量
      if (savedModule !== undefined) { win.module = savedModule }
      if (savedExports !== undefined) { win.exports = savedExports }
      if (savedDefine !== undefined) { win.define = savedDefine }
      resolve()
    }
    script.onerror = () => {
      // 恢复
      if (savedModule !== undefined) { win.module = savedModule }
      if (savedExports !== undefined) { win.exports = savedExports }
      if (savedDefine !== undefined) { win.define = savedDefine }
      reject(new Error(formatPaasResourceErrorMessage(`${globalName} SDK`, src)))
    }
    document.head.appendChild(script)
  })
}
