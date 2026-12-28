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

import {
  injectLink,
  removeClassesByPrefix,
  removeInjectedLinks,
  removeInlineCssVars,
} from '@/utils/sdk'

/** 设备管理 SDK 静态资源路径片段（含 ant-theme/*.css）。 */
const DEVICE_SDK_PATH = '/paasjs-demo/device-manager-sdk/'
/** 设备管理 SDK 挂在 html/body 上的主题 class 前缀（udm-theme-light/dark）。 */
const THEME_CLASS_PREFIX = 'udm-theme-'
/** SDK 自有主题变量前缀：html 与 body 的 inline style 上都会写入。 */
const OWN_VAR_PREFIX = '--udm-'
/**
 * SDK 写在 html/body inline style 上的 FH2 通用主题变量前缀。
 * html 上可能已有其他 SDK 的变量，按初始化前后差异记录归属并恢复，不能一律删除。
 */
const SHARED_VAR_PREFIX = '--fh2-'

/** 保留变量值及 !important，恢复其他 SDK 的主题时不能丢掉优先级。 */
interface CssVariable {
  value: string
  priority: string
}

/** 离开设备管理页时从全局抹掉的样式副作用快照，用于下次进入时原样恢复。 */
interface DeviceSdkGlobalsSnapshot {
  htmlClasses: string[]
  bodyClasses: string[]
  htmlVars: Record<string, string>
  htmlSharedVars: Record<string, CssVariable>
  bodyVars: Record<string, string>
  linkHrefs: string[]
}

/** 模块级快照：SDK 的主题初始化只在首次 setup 时执行，重进页面不会重写，必须由我们恢复。 */
let snapshot: DeviceSdkGlobalsSnapshot | null = null
/** 进入设备管理之前的共享变量，以及此次设备管理写入的变量。 */
let htmlSharedVarsBeforeSetup: Record<string, CssVariable> = {}
let deviceHtmlSharedVars: Record<string, CssVariable> = {}

/** 读取 html 上的共享变量，只关注 inline 声明，CSS 默认主题无需改动。 */
function readHtmlSharedVars(): Record<string, CssVariable> {
  const style = document.documentElement.style
  const vars: Record<string, CssVariable> = {}
  for (const name of Array.from(style)) {
    if (name.startsWith(SHARED_VAR_PREFIX)) {
      vars[name] = { value: style.getPropertyValue(name), priority: style.getPropertyPriority(name) }
    }
  }
  return vars
}

/** 判断声明是否一致，用来识别 SDK 改写及避免覆盖后来的主题修改。 */
function sameVariable(first: CssVariable | undefined, second: CssVariable): boolean {
  return first?.value === second.value && first.priority === second.priority
}

/**
 * 设备管理 setup 完成（包括失败）后记录其改写的 html 共享变量。
 * 必须与初始化前的 restoreDeviceSdkGlobals 配对，避免误清其他 SDK 的变量。
 */
export function captureDeviceSdkGlobals(): void {
  deviceHtmlSharedVars = Object.fromEntries(
    Object.entries(readHtmlSharedVars()).filter(([name, variable]) => (
      !sameVariable(htmlSharedVarsBeforeSetup[name], variable)
    )),
  )
}

/** 只回滚仍属于设备管理的共享变量，其他 SDK 后来写入的值原样保留。 */
function restorePreviousHtmlSharedVars(): void {
  const current = readHtmlSharedVars()
  const style = document.documentElement.style
  for (const [name, variable] of Object.entries(deviceHtmlSharedVars)) {
    if (!sameVariable(current[name], variable)) {
      continue
    }
    const previous = htmlSharedVarsBeforeSetup[name]
    if (previous) {
      style.setProperty(name, previous.value, previous.priority)
    } else {
      style.removeProperty(name)
    }
  }
}

/** 把变量集合写回元素 inline style。 */
function restoreInlineCssVars(el: HTMLElement, vars: Record<string, string>): void {
  for (const [name, value] of Object.entries(vars)) {
    el.style.setProperty(name, value)
  }
}

/**
 * 抹掉设备管理 SDK 留在全局的样式副作用，并保存快照（HYAPP-212697）。
 *
 * 该 SDK 在 html/body 的 inline style 写入浅色 --fh2-* 变量并挂 udm-theme-light 类；
 * 离开页面不清理会把航线编辑器弹窗、设备小窗的深色按钮背景覆盖为白色。
 */
export function stripDeviceSdkGlobals(): void {
  snapshot = {
    htmlClasses: removeClassesByPrefix(document.documentElement, THEME_CLASS_PREFIX),
    bodyClasses: removeClassesByPrefix(document.body, THEME_CLASS_PREFIX),
    htmlVars: removeInlineCssVars(document.documentElement, [OWN_VAR_PREFIX]),
    htmlSharedVars: deviceHtmlSharedVars,
    bodyVars: removeInlineCssVars(document.body, [OWN_VAR_PREFIX, SHARED_VAR_PREFIX]),
    linkHrefs: removeInjectedLinks(DEVICE_SDK_PATH),
  }
  restorePreviousHtmlSharedVars()
  deviceHtmlSharedVars = {}
}

/**
 * 记录进入前的共享主题，并恢复 {@link stripDeviceSdkGlobals} 保存的设备管理样式。
 * 无快照时只记录主题，不修改 DOM（首次进入）。
 *
 * 必须在 SDK 初始化之前调用：SDK 重复 setup 不会重写主题，不恢复则设备列表样式错乱。
 */
export function restoreDeviceSdkGlobals(): void {
  htmlSharedVarsBeforeSetup = readHtmlSharedVars()
  deviceHtmlSharedVars = {}
  if (!snapshot) {
    return
  }
  const saved = snapshot
  snapshot = null

  document.documentElement.classList.add(...saved.htmlClasses)
  document.body.classList.add(...saved.bodyClasses)
  restoreInlineCssVars(document.documentElement, saved.htmlVars)
  for (const [name, variable] of Object.entries(saved.htmlSharedVars)) {
    document.documentElement.style.setProperty(name, variable.value, variable.priority)
  }
  deviceHtmlSharedVars = saved.htmlSharedVars
  restoreInlineCssVars(document.body, saved.bodyVars)
  saved.linkHrefs.forEach(injectLink)
}
