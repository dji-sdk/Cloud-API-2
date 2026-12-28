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

import { describe, it, expect } from 'vitest'
import { describeUnavailable } from './executionAvailability'

describe('describeUnavailable', () => {
  it('describeUnavailable_shouldReturnNoMediaLabel_whenNoPhoto', () => {
    expect(describeUnavailable('NO_PHOTO').label).toBe('无媒体')
  })

  it('describeUnavailable_shouldExplainPath_whenPathUnrecognized', () => {
    const display = describeUnavailable('PATH_UNRECOGNIZED')
    expect(display.label).toBe('路径无法识别')
    expect(display.tip).toContain('有照片')
  })

  it('describeUnavailable_shouldSuggestRetry_whenQueryFailed', () => {
    const display = describeUnavailable('QUERY_FAILED')
    expect(display.label).toBe('查询失败')
    expect(display.tip).toContain('重试')
  })

  it('describeUnavailable_shouldFallbackToDefault_whenReasonMissingOrUnknown', () => {
    expect(describeUnavailable(undefined).label).toBe('无媒体')
    expect(describeUnavailable(null).label).toBe('无媒体')
    expect(describeUnavailable('SOMETHING_NEW').tip).toBe('该执行无可用媒体文件夹，无法重建')
  })
})
