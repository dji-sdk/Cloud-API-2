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

import { describe, it, expect, afterEach } from 'vitest'
import { installCockpitCompatStubs, resetCockpitCompatStubs } from './cockpitCompat'

/** 读取桩函数，避免在断言里反复做类型断言 */
function getStub(): unknown {
  return (window as unknown as Record<string, unknown>).monitorWindowChange
}

describe('cockpitCompat', () => {
  afterEach(() => {
    resetCockpitCompatStubs()
  })

  it('monitorWindowChange_shouldBeInjected_whenInstallCalled', () => {
    installCockpitCompatStubs()

    expect(typeof getStub()).toBe('function')
  })

  it('monitorWindowChange_shouldNotThrow_whenRemoveEventListenerCalled', () => {
    installCockpitCompatStubs()

    // 驾驶舱卸载钩子的原始写法：引用 monitorWindowChange 作为第二实参
    expect(() => {
      document.addEventListener('visibilitychange', getStub() as EventListener)
      document.removeEventListener('visibilitychange', getStub() as EventListener)
    }).not.toThrow()
  })

  it('install_shouldKeepSameReference_whenCalledTwice', () => {
    installCockpitCompatStubs()
    const first = getStub()
    installCockpitCompatStubs()

    expect(getStub()).toBe(first)
  })

  it('install_shouldNotOverrideExistingImplementation', () => {
    const realImplementation = (): void => {}
    ;(window as unknown as Record<string, unknown>).monitorWindowChange = realImplementation

    installCockpitCompatStubs()

    expect(getStub()).toBe(realImplementation)
  })
})