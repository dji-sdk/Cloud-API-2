/**
 * Copyright 2025-2026 DJI. All rights reserved.
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import { onBeforeUnmount } from 'vue'
import { ensureFH2Map, releaseFH2Map, releaseFH2MapIfDetached } from './useFH2'

/** 全部地图消费者共享队列；Vue 路由切换不会等待组件的异步卸载钩子。 */
let mapTask: Promise<void> = Promise.resolve()

/** 地图消费者的生命周期接口。 */
interface FH2MapLifecycle {
  /** 排队起图和加载；异步回调写状态前须检查 isCurrent。 */
  load: (action: (isCurrent: () => boolean) => void | Promise<void>) => Promise<void>
  /** 使旧加载失效，等待在途加载结束后销毁本消费者的资源。 */
  destroy: () => Promise<void>
}

/** 串行执行地图操作；失败交给调用方处理，不污染后续任务。 */
function enqueue(action: () => Promise<void>): Promise<void> {
  const task = mapTask.then(action)
  mapTask = task.then(() => undefined, () => undefined)
  return task
}

/**
 * 管理一个地图消费者，跨页面串行化完整的加载/销毁过程。
 *
 * @param name 消费者名称，用于定位卸载错误
 * @param teardown SDK 销毁操作（包括组件自己的订阅解绑）
 * @return 本消费者的加载与销毁入口；组件卸载时自动登记销毁
 */
export function useFH2MapLifecycle(
  name: string,
  teardown: () => boolean | void | Promise<boolean | void>,
): FH2MapLifecycle {
  let version = 0
  let disposed = false
  let ownsMap = false
  let pendingDestroy: Promise<void> | null = null

  function load(action: (isCurrent: () => boolean) => void | Promise<void>): Promise<void> {
    const request = ++version
    const isCurrent = (): boolean => !disposed && request === version
    return enqueue(async () => {
      if (!isCurrent()) {
        return
      }
      // 起图失败也可能留下部分资源，离开时仍需进入清理流程。
      ownsMap = true
      try {
        await ensureFH2Map()
        if (isCurrent()) {
          await action(isCurrent)
        }
      } catch (error: unknown) {
        if (isCurrent()) {
          throw error
        }
        // 旧请求不再更新已离开的页面，仍保留诊断信息。
        console.warn(`[FH2:${name}] 已失效的加载失败`, error)
      }
    })
  }

  function destroy(): Promise<void> {
    ++version
    if (pendingDestroy) {
      return pendingDestroy
    }
    pendingDestroy = enqueue(async () => {
      // 等待队列时就离开的消费者从未起图，不能销毁其他页面的实例。
      if (!ownsMap) {
        return
      }
      try {
        const destroyed = await teardown()
        if (destroyed === false && !window.FH2?.destroyMap) {
          // 旧版 SDK 没有独立销毁地图入口，不能把未销毁的地图直接标成已释放。
          releaseFH2MapIfDetached()
        } else {
          if (destroyed === false) {
            // 起图期间离开时还没有组件实例，SDK 返回 false，需要单独回收地图。
            await window.FH2?.destroyMap?.()
          }
          releaseFH2Map()
        }
      } catch (error: unknown) {
        releaseFH2MapIfDetached()
        console.warn(`[FH2:${name}] 卸载失败，已按地图容器对账`, error)
      } finally {
        ownsMap = false
      }
    }).finally(() => {
      pendingDestroy = null
    })
    return pendingDestroy
  }

  onBeforeUnmount(() => {
    disposed = true
    void destroy()
  })

  return { load, destroy }
}
