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

import { describe, it, expect, afterEach, vi } from 'vitest'
import {
  suppressCockpitTeardownNoise,
  stopCockpitTeardownNoise,
} from './cockpitTeardownNoise'

/**
 * 派发一个 unhandledrejection 事件，返回事件对象以便断言 preventDefault 是否生效。
 *
 * @param reason 拒绝原因
 * @return 事件对象
 */
function dispatchRejection(reason: unknown): Event {
  const event = new Event('unhandledrejection', { cancelable: true })
  ;(event as unknown as { reason: unknown }).reason = reason
  window.dispatchEvent(event)
  return event
}

describe('cockpitTeardownNoise', () => {
  afterEach(() => {
    stopCockpitTeardownNoise()
    vi.restoreAllMocks()
  })

  it('mapInstanceNull_shouldBeSuppressed_whenWindowActive', () => {
    suppressCockpitTeardownNoise()

    const event = dispatchRejection(new TypeError('map instance is null'))

    expect(event.defaultPrevented).toBe(true)
  })

  it('abortError_shouldBeSuppressed_whenWindowActive', () => {
    suppressCockpitTeardownNoise()

    const event = dispatchRejection(
      new Error('AbortError: The play() request was interrupted by a call to pause()'),
    )

    expect(event.defaultPrevented).toBe(true)
  })

  it('unknownError_shouldNotBeSuppressed_whenWindowActive', () => {
    suppressCockpitTeardownNoise()

    const event = dispatchRejection(new Error('Network request failed'))

    expect(event.defaultPrevented).toBe(false)
  })

  it('knownNoise_shouldNotBeSuppressed_whenWindowStopped', () => {
    suppressCockpitTeardownNoise()
    stopCockpitTeardownNoise()

    const event = dispatchRejection(new TypeError('map instance is null'))

    expect(event.defaultPrevented).toBe(false)
  })

  it('handler_shouldBeRemoved_whenWindowExpires', () => {
    vi.useFakeTimers()
    suppressCockpitTeardownNoise(1000)

    vi.advanceTimersByTime(1000)
    const event = dispatchRejection(new TypeError('map instance is null'))

    expect(event.defaultPrevented).toBe(false)
    vi.useRealTimers()
  })
})