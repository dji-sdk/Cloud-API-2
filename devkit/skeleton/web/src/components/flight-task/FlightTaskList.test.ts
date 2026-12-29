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
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import FlightTaskList from './FlightTaskList.vue'
import type { FlightTaskInfo, FlightTaskListResponse } from '@/types/flightTask'

// vi.mock 工厂会被提升到 import 之前执行，因此被引用的 mock 必须用 vi.hoisted 一并提升
const { mockPush, mockFetchFlightTaskList, mockPauseFlightTask, mockResumeFlightTask } = vi.hoisted(
  () => ({
    mockPush: vi.fn(),
    mockFetchFlightTaskList: vi.fn(),
    mockPauseFlightTask: vi.fn(),
    mockResumeFlightTask: vi.fn(),
  }),
)

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: mockPush }),
}))

vi.mock('@/api/flightTask', () => ({
  fetchFlightTaskList: (...args: unknown[]) => mockFetchFlightTaskList(...args),
  pauseFlightTask: (...args: unknown[]) => mockPauseFlightTask(...args),
  resumeFlightTask: (...args: unknown[]) => mockResumeFlightTask(...args),
  deleteFlightTask: vi.fn(),
}))

/** 构造飞行任务列表项，默认无冲突标识、无挂起/恢复能力。 */
function buildTask(
  overrides: Partial<FlightTaskInfo> & Pick<FlightTaskInfo, 'taskUuid' | 'name'>,
): FlightTaskInfo {
  return {
    sn: 'SN001',
    status: 'CREATED',
    taskType: 2,
    waylineUuid: 'wl-001',
    createdAt: 1721030400,
    distanceMeters: 0,
    minBatteryCapacity: 0,
    isBreakPointResume: false,
    canSuspend: false,
    canResume: false,
    ...overrides,
  }
}

/** 挂载列表组件并等待首屏请求（composable 的 immediate watch）返回。 */
async function mountList(tasks: FlightTaskInfo[]): Promise<VueWrapper> {
  const response: FlightTaskListResponse = {
    tasks,
    totalCount: tasks.length,
    hasMore: false,
  }
  mockFetchFlightTaskList.mockResolvedValue(response)

  const wrapper = mount(FlightTaskList)
  await flushPromises()
  return wrapper
}

describe('FlightTaskList 时间冲突标识', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('renders_shouldShowConflictBadge_whenTaskIsConflicted', async () => {
    const wrapper = await mountList([
      buildTask({ taskUuid: 'u1', name: '冲突任务', isConflicted: true }),
      buildTask({ taskUuid: 'u2', name: '正常任务' }),
    ])

    const badges = wrapper.findAll('.conflict-badge')
    expect(badges).toHaveLength(1)
    expect(badges[0].text()).toContain('时间冲突')

    // 标识必须挂在冲突任务所在行，不能串行
    const rows = wrapper.findAll('.task-row')
    expect(rows[0].find('.conflict-badge').exists()).toBe(true)
    expect(rows[0].text()).toContain('冲突任务')
    expect(rows[1].find('.conflict-badge').exists()).toBe(false)
  })

  it('renders_shouldNotShowConflictBadge_whenNoTaskIsConflicted', async () => {
    const wrapper = await mountList([
      buildTask({ taskUuid: 'u1', name: '正常任务' }),
      buildTask({ taskUuid: 'u2', name: '另一个正常任务' }),
    ])

    expect(wrapper.findAll('.conflict-badge')).toHaveLength(0)
    expect(wrapper.findAll('.task-row')).toHaveLength(2)
  })

  it('renders_shouldShowConflictBadgeForEach_whenMultipleTasksConflicted', async () => {
    const wrapper = await mountList([
      buildTask({ taskUuid: 'u1', name: '冲突任务甲', isConflicted: true }),
      buildTask({ taskUuid: 'u2', name: '正常任务' }),
      buildTask({ taskUuid: 'u3', name: '冲突任务乙', isConflicted: true }),
    ])

    expect(wrapper.findAll('.conflict-badge')).toHaveLength(2)
  })

  it('renders_shouldExplainConflict_whenBadgeHovered', async () => {
    const wrapper = await mountList([
      buildTask({ taskUuid: 'u1', name: '冲突任务', isConflicted: true }),
    ])

    const title = wrapper.find('.conflict-badge').attributes('title')
    expect(title).toContain('同一机场同一时间只能执行一个架次')
  })

  it('renders_shouldSupportTaskWithoutConflictField_whenFieldAbsent', async () => {
    // isConflicted 为可选字段，旧接口不返回该字段时不应报错或误标
    const wrapper = await mountList([buildTask({ taskUuid: 'u1', name: '旧接口任务' })])

    expect(wrapper.find('.conflict-badge').exists()).toBe(false)
    expect(wrapper.text()).toContain('旧接口任务')
  })
})

describe('FlightTaskList 任务操作', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  /**
   * 平台只允许挂起待执行 / 准备中的任务（HYAPP-201219）：
   * 执行中任务不得出现可点击的挂起入口，暂停按钮置灰并说明原因。
   */
  it('renders_shouldDisablePauseAndHideSuspend_whenTaskIsExecuting', async () => {
    const wrapper = await mountList([
      buildTask({ taskUuid: 'u1', name: '执行中任务', status: 'EXECUTING' }),
    ])

    const pauseBtn = wrapper.find('.action-btn.pause')
    expect(pauseBtn.exists()).toBe(true)
    expect(pauseBtn.attributes('disabled')).toBeDefined()
    expect(pauseBtn.attributes('title')).toContain('驾驶舱')
    expect(wrapper.find('.action-btn.suspend').exists()).toBe(false)
  })

  it('renders_shouldShowSuspend_whenTaskCanSuspend', async () => {
    const wrapper = await mountList([
      buildTask({ taskUuid: 'u1', name: '待执行', status: 'CREATED', canSuspend: true }),
      buildTask({ taskUuid: 'u2', name: '准备中', status: 'PREPARING', canSuspend: true }),
    ])

    const rows = wrapper.findAll('.task-row')
    expect(rows[0].find('.action-btn.suspend').exists()).toBe(true)
    expect(rows[1].find('.action-btn.suspend').exists()).toBe(true)
  })

  it('renders_shouldShowResumeOnlyForSuspended_whenPausedInFlight', async () => {
    const wrapper = await mountList([
      buildTask({ taskUuid: 'u1', name: '已挂起', status: 'SUSPENDED', canResume: true }),
      buildTask({ taskUuid: 'u2', name: '飞行中暂停', status: 'PAUSED' }),
    ])

    const rows = wrapper.findAll('.task-row')
    expect(rows[0].find('.action-btn.resume').exists()).toBe(true)
    expect(rows[1].find('.action-btn.resume').exists()).toBe(false)
  })

  /**
   * 平台拒绝操作时仍须重新拉取列表，避免界面继续展示过期状态；
   * 失败原因不能被列表刷新清空。
   */
  it('handleSuspend_shouldRefreshListAndKeepError_whenRejectedByPlatform', async () => {
    const platformMessage = '挂起任务失败: 任务当前状态不允许该操作'
    mockPauseFlightTask.mockRejectedValue(new Error(platformMessage))
    const wrapper = await mountList([
      buildTask({ taskUuid: 'u1', name: '待执行', status: 'CREATED', canSuspend: true }),
    ])
    expect(mockFetchFlightTaskList).toHaveBeenCalledTimes(1)

    await wrapper.find('.action-btn.suspend').trigger('click')
    await flushPromises()

    expect(mockPauseFlightTask).toHaveBeenCalledWith('u1')
    // 初始加载 1 次 + 操作结束后刷新 1 次
    expect(mockFetchFlightTaskList).toHaveBeenCalledTimes(2)
    expect(wrapper.find('.error-bar').text()).toContain(platformMessage)
  })

  it('handleSuspend_shouldRefreshList_whenSuspendSucceeds', async () => {
    mockPauseFlightTask.mockResolvedValue(undefined)
    const wrapper = await mountList([
      buildTask({ taskUuid: 'u1', name: '待执行', status: 'CREATED', canSuspend: true }),
    ])

    await wrapper.find('.action-btn.suspend').trigger('click')
    await flushPromises()

    expect(mockFetchFlightTaskList).toHaveBeenCalledTimes(2)
    expect(wrapper.find('.error-bar').exists()).toBe(false)
  })

  it('handleResume_shouldCallResumeApi_whenTaskIsSuspended', async () => {
    mockResumeFlightTask.mockResolvedValue(undefined)
    const wrapper = await mountList([
      buildTask({ taskUuid: 'u1', name: '已挂起', status: 'SUSPENDED', canResume: true }),
    ])

    await wrapper.find('.action-btn.resume').trigger('click')
    await flushPromises()

    expect(mockResumeFlightTask).toHaveBeenCalledWith('u1')
    expect(mockFetchFlightTaskList).toHaveBeenCalledTimes(2)
  })
})
