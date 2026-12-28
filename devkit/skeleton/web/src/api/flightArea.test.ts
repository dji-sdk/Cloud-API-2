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

import { describe, it, expect, beforeEach, vi } from 'vitest'
import { fetchFlightAreas, updateFlightArea, deleteFlightArea } from './flightArea'
import { authFetch } from '@/api/auth'

vi.mock('@/api/auth', () => ({
  authFetch: vi.fn(),
}))

const authFetchMock = vi.mocked(authFetch)

/** 构造带 JSON 错误体的失败响应 */
function errorResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

/** 构造无法解析为 JSON 的失败响应 */
function plainErrorResponse(status: number): Response {
  return new Response('Bad Gateway', { status })
}

/**
 * 飞行区域 API 错误信息解析单测：后端以 {error} 返回原因，前端需原样透出给用户。
 */
describe('flightArea api 错误信息', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('fetchFlightAreas_shouldThrowServerError_whenBodyHasError', async () => {
    authFetchMock.mockResolvedValue(errorResponse(503, { error: '底座 SDK 未就绪：x' }))

    await expect(fetchFlightAreas()).rejects.toThrow('底座 SDK 未就绪：x')
  })

  it('fetchFlightAreas_shouldThrowFallback_whenBodyNotJson', async () => {
    authFetchMock.mockResolvedValue(plainErrorResponse(502))

    await expect(fetchFlightAreas()).rejects.toThrow('fetchFlightAreas failed: 502')
  })

  it('updateFlightArea_shouldThrowServerError_whenBodyHasError', async () => {
    authFetchMock.mockResolvedValue(errorResponse(400, { error: '底座不支持通过 SDK 修改区域启用状态' }))

    await expect(updateFlightArea('fa_1', { status: 'disable' })).rejects.toThrow('底座不支持通过 SDK 修改区域启用状态')
  })

  it('updateFlightArea_shouldThrowFallback_whenBodyHasNoError', async () => {
    authFetchMock.mockResolvedValue(errorResponse(500, {}))

    await expect(updateFlightArea('fa_1', { name: 'x' })).rejects.toThrow('updateFlightArea failed: 500')
  })

  it('deleteFlightArea_shouldThrowServerError_whenBodyHasError', async () => {
    authFetchMock.mockResolvedValue(errorResponse(502, { error: '删除飞行区域失败：errorCode=1' }))

    await expect(deleteFlightArea('fa_1')).rejects.toThrow('删除飞行区域失败：errorCode=1')
  })

  it('deleteFlightArea_shouldResolve_whenNotFound', async () => {
    authFetchMock.mockResolvedValue(errorResponse(404, { error: 'not found' }))

    await expect(deleteFlightArea('fa_1')).resolves.toBeUndefined()
  })
})
