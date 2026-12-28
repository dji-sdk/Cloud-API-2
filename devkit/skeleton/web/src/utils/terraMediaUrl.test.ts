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

import { describe, it, expect, vi, beforeEach } from 'vitest'

const getTokenMock = vi.hoisted(() => vi.fn<() => string | null>())

vi.mock('@/api/auth', () => ({
  getToken: getTokenMock,
}))

import { buildTerraMediaUrl } from './terraMediaUrl'

const API_PREFIX = '/pf-devkit/ai-plugin/skeleton'

describe('buildTerraMediaUrl', () => {
  beforeEach(() => {
    getTokenMock.mockReset()
    getTokenMock.mockReturnValue('jwt-abc')
  })

  it('buildTerraMediaUrl_shouldPrefixApiBaseAndAppendToken_whenBackendRelativePath', () => {
    expect(buildTerraMediaUrl('/api/v1/terra/media/report/task-1')).toBe(
      `${API_PREFIX}/api/v1/terra/media/report/task-1?token=jwt-abc`
    )
  })

  it('buildTerraMediaUrl_shouldEncodeToken', () => {
    getTokenMock.mockReturnValue('a+b/c=')
    expect(buildTerraMediaUrl('/api/v1/terra/media/thumb/9')).toBe(
      `${API_PREFIX}/api/v1/terra/media/thumb/9?token=a%2Bb%2Fc%3D`
    )
  })

  it('buildTerraMediaUrl_shouldOmitToken_whenNotLoggedIn', () => {
    getTokenMock.mockReturnValue(null)
    expect(buildTerraMediaUrl('/api/v1/terra/media/thumb/9')).toBe(
      `${API_PREFIX}/api/v1/terra/media/thumb/9`
    )
  })

  it('buildTerraMediaUrl_shouldUseAmpersand_whenUrlAlreadyHasQuery', () => {
    expect(buildTerraMediaUrl('/api/v1/terra/media/thumb/9?v=2')).toBe(
      `${API_PREFIX}/api/v1/terra/media/thumb/9?v=2&token=jwt-abc`
    )
  })

  it('buildTerraMediaUrl_shouldKeepUrl_whenAlreadyPrefixed', () => {
    const url = `${API_PREFIX}/api/v1/terra/media/report/task-1`
    expect(buildTerraMediaUrl(url)).toBe(`${url}?token=jwt-abc`)
  })

  it('buildTerraMediaUrl_shouldKeepAbsoluteUrlUntouched_whenExternal', () => {
    // 外部直链（如 mock 数据的 CDN 地址）不属于本后端，不拼前缀、不泄露 token
    expect(buildTerraMediaUrl('https://cdn.example.com/a.png')).toBe('https://cdn.example.com/a.png')
  })

  it('buildTerraMediaUrl_shouldReturnEmpty_whenNullOrBlank', () => {
    expect(buildTerraMediaUrl(null)).toBe('')
    expect(buildTerraMediaUrl(undefined)).toBe('')
    expect(buildTerraMediaUrl('')).toBe('')
  })
})
