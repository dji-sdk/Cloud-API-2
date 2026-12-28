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

import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import {
  ensureFH2Init,
  ensureFH2Map,
  releaseFH2Map,
  releaseFH2MapIfDetached,
  resetFH2State,
} from './useFH2'

/** window.__FH_CONFIG__ 的最小类型，便于在测试中直接赋值 */
type FhConfig = Record<string, string | undefined>

/** paas.js 的 window.FH2 测试替身：只保留本用例关心的三个入口 */
interface FH2Stub {
  initConfig: ReturnType<typeof vi.fn>
  initNotifyCenter: ReturnType<typeof vi.fn>
  loadMap: ReturnType<typeof vi.fn>
}

/**
 * 预置 window.FH2 可让 loadPaasScript 直接 resolve，
 * 无需在 jsdom 中真正加载远程 paas.js 脚本。
 */
function stubFH2(): FH2Stub {
  const calls: string[] = []
  const stub: FH2Stub = {
    initConfig:       vi.fn(() => { calls.push('initConfig') }),
    initNotifyCenter: vi.fn(() => { calls.push('initNotifyCenter') }),
    loadMap:          vi.fn(() => { calls.push('loadMap') }),
  }
  ;(window as unknown as { FH2?: FH2Stub; __fh2Calls?: string[] }).FH2 = stub
  ;(window as unknown as { __fh2Calls?: string[] }).__fh2Calls = calls
  return stub
}

/** 读取按时间顺序记录的调用序列 */
function callOrder(): string[] {
  return (window as unknown as { __fh2Calls: string[] }).__fh2Calls
}

describe('useFH2', () => {
  beforeEach(() => {
    resetFH2State()
    ;(window as unknown as { __FH_CONFIG__?: FhConfig }).__FH_CONFIG__ = {
      FH2_ADDRESS: 'http://fh2.example.test',
      FH2_PORT: '30812',
    }
  })

  afterEach(() => {
    resetFH2State()
    delete (window as unknown as { FH2?: unknown }).FH2
    delete (window as unknown as { __FH_CONFIG__?: unknown }).__FH_CONFIG__
    vi.restoreAllMocks()
  })

  describe('ensureFH2Init', () => {
    it('initConfigAndNotifyCenter_shouldBeCalledOnce_whenInitTwice', async () => {
      const fh2 = stubFH2()

      await ensureFH2Init()
      await ensureFH2Init()

      expect(fh2.initConfig).toHaveBeenCalledTimes(1)
      expect(fh2.initNotifyCenter).toHaveBeenCalledTimes(1)
    })

    /**
     * 回归用例：航线编辑器 / 航线回放等自带地图的 SDK 只需要 paas.js 注入的
     * window.URANUS_LANGUAGE，不需要 FH2 自己的地图微应用。
     * 一旦 ensureFH2Init 顺带调用 FH2.loadMap，FH2 地图会与自带地图争抢同一个
     * #map-app-global 容器与 'global' 地图作用域：刷新页面（资源命中缓存）时
     * FH2 的地图后到并顶掉编辑器的 Cesium canvas，导致编辑器相机所在 canvas
     * 尺寸归零（getPickRay 返回 undefined → setView 抛 TypeError），
     * 地图操作组件注册中断，#add-route 加点按钮不再出现。
     */
    it('loadMap_shouldNotBeCalled_whenOnlyInitRequested', async () => {
      const fh2 = stubFH2()

      await ensureFH2Init()

      expect(fh2.loadMap).not.toHaveBeenCalled()
    })
  })

  describe('ensureFH2Map', () => {
    it('loadMap_shouldSharePendingMount_whenRequestedConcurrently', async () => {
      const fh2 = stubFH2()
      let finish!: () => void
      fh2.loadMap.mockImplementationOnce(() => new Promise<void>((resolve) => { finish = resolve }))
      const first = ensureFH2Map()
      const second = ensureFH2Map()
      await flushPromises()
      expect(fh2.loadMap).toHaveBeenCalledTimes(1)
      finish()
      await Promise.all([first, second])
      await ensureFH2Map()
      expect(fh2.loadMap).toHaveBeenCalledTimes(1)
    })

    it('loadMap_shouldRetry_whenPreviousAsyncMountRejected', async () => {
      const fh2 = stubFH2()
      fh2.loadMap.mockRejectedValueOnce(new Error('mount failed'))
      await expect(ensureFH2Map()).rejects.toThrow('mount failed')
      await ensureFH2Map()
      expect(fh2.loadMap).toHaveBeenCalledTimes(2)
    })

    it('loadMap_shouldBeCalled_whenMapConsumerRequestsIt', async () => {
      const fh2 = stubFH2()

      await ensureFH2Map()

      expect(fh2.loadMap).toHaveBeenCalledTimes(1)
    })

    it('loadMap_shouldBeCalledOnce_whenRequestedTwice', async () => {
      const fh2 = stubFH2()

      await ensureFH2Map()
      await ensureFH2Map()

      expect(fh2.loadMap).toHaveBeenCalledTimes(1)
    })

    it('loadMap_shouldRunAfterInit_whenNotInitializedYet', async () => {
      stubFH2()

      await ensureFH2Map()

      expect(callOrder()).toEqual(['initConfig', 'initNotifyCenter', 'loadMap'])
    })

    it('loadMap_shouldStillBeCalled_whenInitAlreadyDone', async () => {
      const fh2 = stubFH2()

      await ensureFH2Init()
      await ensureFH2Map()

      expect(fh2.initConfig).toHaveBeenCalledTimes(1)
      expect(fh2.loadMap).toHaveBeenCalledTimes(1)
    })

    /**
     * 回归用例：destroyCockpit() / destroyDeviceWindow() 不带参数调用时，
     * SDK 会一并销毁地图与 project-app。若不复位内部状态，afterRestart 场景
     * （返回上级重进、切换设备）会跳过 loadMap，把 loadCockpit 挂在一个
     * 已销毁的地图上，表现为 map instance is null 类报错。
     */
    it('loadMap_shouldBeCalledAgain_whenMapReleasedBySdkDestroy', async () => {
      const fh2 = stubFH2()

      await ensureFH2Map()
      releaseFH2Map()
      await ensureFH2Map()

      expect(fh2.loadMap).toHaveBeenCalledTimes(2)
    })

    it('loadMap_shouldNotBeCalledAgain_whenMapNotReleased', async () => {
      const fh2 = stubFH2()

      await ensureFH2Map()
      await ensureFH2Map()

      expect(fh2.loadMap).toHaveBeenCalledTimes(1)
    })
  })

  describe('releaseFH2MapIfDetached', () => {
    /** 创建/清空 FH2 地图挂载容器，用于模拟销毁后容器是否还留有渲染产物 */
    function mountMapContainer(withChild: boolean): void {
      const container = document.createElement('div')
      container.id = 'map-app-global'
      if (withChild) {
        container.appendChild(document.createElement('canvas'))
      }
      document.body.appendChild(container)
    }

    afterEach(() => {
      document.getElementById('map-app-global')?.remove()
    })

    it('loadMap_shouldNotBeCalledAgain_whenContainerStillRendered', async () => {
      const fh2 = stubFH2()
      await ensureFH2Map()
      mountMapContainer(true)

      releaseFH2MapIfDetached()
      await ensureFH2Map()

      expect(fh2.loadMap).toHaveBeenCalledTimes(1)
    })

    it('loadMap_shouldBeCalledAgain_whenContainerEmptied', async () => {
      const fh2 = stubFH2()
      await ensureFH2Map()
      mountMapContainer(false)

      releaseFH2MapIfDetached()
      await ensureFH2Map()

      expect(fh2.loadMap).toHaveBeenCalledTimes(2)
    })

    it('loadMap_shouldBeCalledAgain_whenContainerMissing', async () => {
      const fh2 = stubFH2()
      await ensureFH2Map()

      releaseFH2MapIfDetached()
      await ensureFH2Map()

      expect(fh2.loadMap).toHaveBeenCalledTimes(2)
    })
  })
})
