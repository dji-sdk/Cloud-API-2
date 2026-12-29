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

import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { injectLink } from '@/utils/sdk'
import { captureDeviceSdkGlobals, restoreDeviceSdkGlobals, stripDeviceSdkGlobals } from './useDeviceSdkStyleGuard'

const SDK_CSS = 'http://fh2/paasjs-demo/device-manager-sdk/index.css'
const SDK_THEME_CSS = 'http://fh2/paasjs-demo/device-manager-sdk/ant-theme/light.css'
const WAYLINE_CSS = 'http://fh2/paasjs-demo/wayline-edit-sdk/index.css'

/** 模拟设备管理 SDK 初始化后留在全局的副作用。 */
function simulateDeviceSdkSetup(): void {
  document.body.classList.add('udm-theme-light')
  document.body.style.setProperty('--udm-bg-primary-default', '#FFFFFF')
  document.body.style.setProperty('--fh2-model-content-bg-color', '#FFFFFF')
  document.documentElement.style.setProperty('--udm-bg-primary-default', '#FFFFFF')
  document.documentElement.style.setProperty('--fh2-basic-bg-color', '#FFFFFF')
  injectLink(SDK_CSS)
  injectLink(SDK_THEME_CSS)
  captureDeviceSdkGlobals()
}

function sdkLinkCount(): number {
  return Array.from(document.querySelectorAll('link')).filter((l) => l.href.includes('device-manager-sdk')).length
}

beforeEach(() => {
  // 清掉模块级快照，保证用例互不影响
  restoreDeviceSdkGlobals()
})

afterEach(() => {
  // 消费测试中的退出快照，再清理 DOM，避免下一用例恢复上一次的 SDK 变量。
  restoreDeviceSdkGlobals()
  document.head.replaceChildren()
  document.documentElement.className = ''
  document.body.className = ''
  document.documentElement.removeAttribute('style')
  document.body.removeAttribute('style')
})

describe('stripDeviceSdkGlobals', () => {
  it('stripDeviceSdkGlobals_shouldRemoveThemeSideEffects_whenSdkWasSetUp', () => {
    simulateDeviceSdkSetup()

    stripDeviceSdkGlobals()

    expect(document.body.classList.contains('udm-theme-light')).toBe(false)
    expect(document.body.style.getPropertyValue('--udm-bg-primary-default')).toBe('')
    expect(document.body.style.getPropertyValue('--fh2-model-content-bg-color')).toBe('')
    expect(document.documentElement.style.getPropertyValue('--udm-bg-primary-default')).toBe('')
    // 设备管理实际也会写 html：遗留白底会让小窗的浅色“机场直播”文字不可读。
    expect(document.documentElement.style.getPropertyValue('--fh2-basic-bg-color')).toBe('')
    expect(sdkLinkCount()).toBe(0)
  })

  it('stripDeviceSdkGlobals_shouldKeepOtherSdkStyles_whenStripping', () => {
    simulateDeviceSdkSetup()
    injectLink(WAYLINE_CSS)
    // html 上的 --fh2-* 属于航线编辑器等其他 SDK，不能被清掉
    document.documentElement.style.setProperty('--fh2-model-content-bg-color', '#1c1c1c')

    stripDeviceSdkGlobals()

    expect(document.documentElement.style.getPropertyValue('--fh2-model-content-bg-color')).toBe('#1c1c1c')
    expect(Array.from(document.querySelectorAll('link')).map((l) => l.href)).toEqual([WAYLINE_CSS])
  })

  it('stripDeviceSdkGlobals_shouldRestorePreviousSharedVariable_whenSdkOverwritesIt', () => {
    document.documentElement.style.setProperty('--fh2-basic-bg-color', '#232323')
    document.documentElement.style.setProperty('--fh2-foreign-color', '#123456')
    // 模拟从其他 SDK 页面进入设备管理时记录已有主题。
    restoreDeviceSdkGlobals()
    simulateDeviceSdkSetup()

    stripDeviceSdkGlobals()

    expect(document.documentElement.style.getPropertyValue('--fh2-basic-bg-color')).toBe('#232323')
    expect(document.documentElement.style.getPropertyValue('--fh2-foreign-color')).toBe('#123456')
  })

  it('stripDeviceSdkGlobals_shouldKeepLaterThemeChange_whenAnotherSdkRewritesSameVariable', () => {
    simulateDeviceSdkSetup()
    document.documentElement.style.setProperty('--fh2-basic-bg-color', '#1c1c1c')

    stripDeviceSdkGlobals()

    expect(document.documentElement.style.getPropertyValue('--fh2-basic-bg-color')).toBe('#1c1c1c')
  })
})

describe('restoreDeviceSdkGlobals', () => {
  it('restoreDeviceSdkGlobals_shouldRecoverEverything_afterStrip', () => {
    simulateDeviceSdkSetup()
    stripDeviceSdkGlobals()

    restoreDeviceSdkGlobals()

    expect(document.body.classList.contains('udm-theme-light')).toBe(true)
    expect(document.body.style.getPropertyValue('--udm-bg-primary-default')).toBe('#FFFFFF')
    expect(document.body.style.getPropertyValue('--fh2-model-content-bg-color')).toBe('#FFFFFF')
    expect(document.documentElement.style.getPropertyValue('--udm-bg-primary-default')).toBe('#FFFFFF')
    expect(document.documentElement.style.getPropertyValue('--fh2-basic-bg-color')).toBe('#FFFFFF')
    expect(sdkLinkCount()).toBe(2)
  })

  it('restoreDeviceSdkGlobals_shouldDoNothing_whenNoSnapshot', () => {
    expect(() => restoreDeviceSdkGlobals()).not.toThrow()
    expect(document.body.className).toBe('')
    expect(sdkLinkCount()).toBe(0)
  })

  it('restoreDeviceSdkGlobals_shouldRestoreOnlyOnce_perStrip', () => {
    simulateDeviceSdkSetup()
    stripDeviceSdkGlobals()
    restoreDeviceSdkGlobals()
    document.body.classList.remove('udm-theme-light')

    restoreDeviceSdkGlobals()

    expect(document.body.classList.contains('udm-theme-light')).toBe(false)
  })

  it('restoreDeviceSdkGlobals_shouldUseNewBaseline_whenDeviceManagerReenters', () => {
    simulateDeviceSdkSetup()
    stripDeviceSdkGlobals()
    document.documentElement.style.setProperty('--fh2-basic-bg-color', '#242424')

    restoreDeviceSdkGlobals()
    expect(document.documentElement.style.getPropertyValue('--fh2-basic-bg-color')).toBe('#FFFFFF')
    // SDK 重复 setup 不重写主题，仍须在第二次离开时恢复新的前页主题。
    captureDeviceSdkGlobals()
    stripDeviceSdkGlobals()

    expect(document.documentElement.style.getPropertyValue('--fh2-basic-bg-color')).toBe('#242424')
  })
})
