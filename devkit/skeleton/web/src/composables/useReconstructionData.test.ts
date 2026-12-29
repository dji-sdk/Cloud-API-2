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
import type { WaylineExecutionItem } from '@/types/wayline'

vi.mock('@/api/wayline', () => ({
  fetchWaylineList: vi.fn(),
  fetchWaylineExecutions: vi.fn(),
}))

import { fetchWaylineList, fetchWaylineExecutions } from '@/api/wayline'
import { useReconstructionData } from './useReconstructionData'

const WAYLINE_ID = 'wl-1'

function makeExecution(overrides: Partial<WaylineExecutionItem>): WaylineExecutionItem {
  return {
    id: 'ex-1',
    name: 'exec',
    photoCount: 10,
    createdAt: 1,
    folderId: 100,
    unavailableReason: null,
    ...overrides,
  }
}

async function setup() {
  vi.mocked(fetchWaylineList).mockResolvedValue({
    waylines: [{ uuid: WAYLINE_ID, name: 'wl', waylineType: '面状航线', updatedAt: 1 }],
    total: 1,
  } as never)
  const data = useReconstructionData()
  await data.loadWaylines()
  return data
}

describe('loadExecutions', () => {
  beforeEach(() => {
    vi.mocked(fetchWaylineList).mockReset()
    vi.mocked(fetchWaylineExecutions).mockReset()
  })

  it('loadExecutions_shouldNotRefetch_whenReExpandedAfterSuccess', async () => {
    vi.mocked(fetchWaylineExecutions).mockResolvedValue({
      waylineUuid: WAYLINE_ID,
      waylineName: 'wl',
      executions: [makeExecution({})],
    })
    const data = await setup()

    await data.loadExecutions(WAYLINE_ID) // 首次展开并拉取
    await data.loadExecutions(WAYLINE_ID) // 收起
    await data.loadExecutions(WAYLINE_ID) // 再展开

    expect(fetchWaylineExecutions).toHaveBeenCalledTimes(1)
    expect(data.waylines.value[0].expanded).toBe(true)
  })

  it('loadExecutions_shouldRefetch_whenReExpandedAfterQueryFailed', async () => {
    vi.mocked(fetchWaylineExecutions)
      .mockResolvedValueOnce({
        waylineUuid: WAYLINE_ID,
        waylineName: 'wl',
        executions: [makeExecution({ folderId: null, photoCount: 0, unavailableReason: 'QUERY_FAILED' })],
      })
      .mockResolvedValueOnce({
        waylineUuid: WAYLINE_ID,
        waylineName: 'wl',
        executions: [makeExecution({})],
      })
    const data = await setup()

    await data.loadExecutions(WAYLINE_ID) // 首次：QUERY_FAILED，展开
    expect(data.waylines.value[0].expanded).toBe(true)

    await data.loadExecutions(WAYLINE_ID) // 收起，不应请求
    expect(data.waylines.value[0].expanded).toBe(false)
    expect(fetchWaylineExecutions).toHaveBeenCalledTimes(1)

    await data.loadExecutions(WAYLINE_ID) // 再展开，应重新请求
    expect(fetchWaylineExecutions).toHaveBeenCalledTimes(2)
    expect(data.waylines.value[0].executions[0].available).toBe(true)
    expect(data.waylines.value[0].expanded).toBe(true)
  })
})
