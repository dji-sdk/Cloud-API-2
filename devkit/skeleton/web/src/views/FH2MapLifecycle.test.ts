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

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises, type VueWrapper } from '@vue/test-utils'
import { defineComponent } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import CockpitView from './CockpitView.vue'
import DeviceWindowView from './DeviceWindowView.vue'
import { resetFH2State } from '@/composables/useFH2'
import { resetCockpitCompatStubs } from '@/utils/cockpitCompat'
import { uninstallEmptyJsonBodyFallback } from '@/utils/emptyJsonBodyFallback'
import { stopCockpitTeardownNoise } from '@/utils/cockpitTeardownNoise'

vi.mock('@/api/devices', () => ({ fetchDevices: vi.fn(async () => []) }))

/** 可控异步关卡，模拟 SDK 加载或卸载仍在途。 */
function deferred(): { promise: Promise<void>; resolve: () => void; reject: (error: Error) => void } {
  let resolve!: () => void
  let reject!: (error: Error) => void
  const promise = new Promise<void>((done, fail) => { resolve = done; reject = fail })
  return { promise, resolve, reject }
}

/** SDK 替身保留异步边界，并实际向当前地图容器挂载产物。 */
function createSdk() {
  return {
    initConfig: vi.fn(), initNotifyCenter: vi.fn(),
    loadMap: vi.fn<() => void | Promise<void>>(() => {
      document.getElementById('map-app-global')?.appendChild(document.createElement('canvas'))
    }),
    loadDeviceWindow: vi.fn(async () => []),
    updateDeviceWindow: vi.fn(),
    destroyDeviceWindow: vi.fn<() => Promise<boolean | void>>(async () => {
      document.getElementById('map-app-global')?.replaceChildren()
    }),
    destroyMap: vi.fn(async () => true),
    loadCockpit: vi.fn(), destroyCockpit: vi.fn<() => void | Promise<boolean>>(),
    subscribe: vi.fn(), unsubscribe: vi.fn(),
  }
}

describe('FH2 跨路由地图生命周期', () => {
  let wrapper: VueWrapper
  let router: Router
  let sdk: ReturnType<typeof createSdk>
  let teardown: ReturnType<typeof deferred>
  let loading: ReturnType<typeof deferred>

  beforeEach(async () => {
    resetFH2State()
    teardown = deferred()
    loading = deferred()
    sdk = createSdk()
    sdk.destroyDeviceWindow.mockImplementationOnce(async () => {
      await teardown.promise
      document.getElementById('map-app-global')?.replaceChildren()
    })
    vi.stubGlobal('FH2', sdk)
    vi.stubGlobal('__FH_CONFIG__', { FH2_ADDRESS: 'http://fh2.example.test' })
    router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/device-window', component: DeviceWindowView },
        { path: '/cockpit', component: CockpitView },
        { path: '/empty', component: { template: '<div />' } },
      ],
    })
    await router.push('/device-window')
    await router.isReady()
    wrapper = mount(defineComponent({
      template: '<RouterView v-slot="{ Component }"><Transition mode="out-in"><component :is="Component" /></Transition></RouterView>',
    }), {
      attachTo: document.body,
      global: { plugins: [router], stubs: { SDKLoadingMask: true, DeviceSelector: true } },
    })
    await flushPromises()
  })

  afterEach(async () => {
    loading.resolve()
    teardown.resolve()
    await flushPromises()
    wrapper.unmount()
    await flushPromises()
    stopCockpitTeardownNoise()
    resetCockpitCompatStubs()
    uninstallEmptyJsonBodyFallback()
    resetFH2State()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
    document.body.replaceChildren()
  })

  async function loadDeviceWindow(): Promise<void> {
    await wrapper.get('input').setValue('drone-a')
    await wrapper.get('.btn-primary').trigger('click')
    await flushPromises()
  }

  it('loadCockpit_shouldWaitAndReloadMap_whenPreviousRouteIsTearingDown', async () => {
    await loadDeviceWindow()
    await router.push('/cockpit?gateway_sn=drone-b')
    await flushPromises()
    expect(sdk.destroyDeviceWindow).toHaveBeenCalledTimes(1)
    expect(sdk.loadCockpit).not.toHaveBeenCalled()
    expect(sdk.loadMap).toHaveBeenCalledTimes(1)

    teardown.resolve()
    await flushPromises()
    expect(sdk.loadMap).toHaveBeenCalledTimes(2)
    expect(sdk.loadCockpit).toHaveBeenCalledTimes(1)
    expect(document.querySelector('#map-app-global canvas')).not.toBeNull()
  })

  it('loadDeviceWindow_shouldWait_whenNewComponentInstanceReenters', async () => {
    await loadDeviceWindow()
    await router.push('/empty')
    await flushPromises()
    await router.push('/device-window')
    await flushPromises()
    await loadDeviceWindow()
    expect(sdk.loadDeviceWindow).toHaveBeenCalledTimes(1)

    teardown.resolve()
    await flushPromises()
    expect(sdk.loadMap).toHaveBeenCalledTimes(2)
    expect(sdk.loadDeviceWindow).toHaveBeenCalledTimes(2)
  })

  it('load_shouldBeCancelled_whenWaitingPageUnmounts', async () => {
    await loadDeviceWindow()
    await router.push('/cockpit?gateway_sn=drone-b')
    await flushPromises()
    await router.push('/empty')
    await flushPromises()
    teardown.resolve()
    await flushPromises()
    expect(sdk.loadCockpit).not.toHaveBeenCalled()
    expect(sdk.destroyCockpit).not.toHaveBeenCalled()
    expect(sdk.loadMap).toHaveBeenCalledTimes(1)
  })

  it('destroy_shouldWaitForLoad_whenPageLeavesDuringSdkLoading', async () => {
    sdk.loadDeviceWindow.mockImplementationOnce(async () => { await loading.promise; return [] })
    await loadDeviceWindow()
    await router.push('/cockpit?gateway_sn=drone-b')
    await flushPromises()
    expect(sdk.destroyDeviceWindow).not.toHaveBeenCalled()
    expect(sdk.loadCockpit).not.toHaveBeenCalled()

    loading.resolve()
    await flushPromises()
    expect(sdk.destroyDeviceWindow).toHaveBeenCalledTimes(1)
    expect(sdk.loadCockpit).not.toHaveBeenCalled()
    teardown.resolve()
    await flushPromises()
    expect(sdk.loadCockpit).toHaveBeenCalledTimes(1)
    expect(sdk.loadMap).toHaveBeenCalledTimes(2)
  })

  it('load_shouldContinue_whenPreviousTeardownRejectsAfterDetaching', async () => {
    vi.spyOn(console, 'warn').mockImplementation(() => {})
    await loadDeviceWindow()
    await router.push('/cockpit?gateway_sn=drone-b')
    await flushPromises()
    teardown.reject(new Error('unmount failed'))
    await flushPromises()
    expect(sdk.loadMap).toHaveBeenCalledTimes(2)
    expect(sdk.loadCockpit).toHaveBeenCalledTimes(1)
  })

  it('destroy_shouldRunOnce_whenCloseIsFollowedByRouteLeave', async () => {
    await loadDeviceWindow()
    await wrapper.get('.btn-secondary').trigger('click')
    await router.push('/cockpit?gateway_sn=drone-b')
    await flushPromises()
    expect(sdk.destroyDeviceWindow).toHaveBeenCalledTimes(1)
    expect(sdk.loadCockpit).not.toHaveBeenCalled()
    teardown.resolve()
    await flushPromises()
    expect(sdk.destroyDeviceWindow).toHaveBeenCalledTimes(1)
    expect(sdk.loadCockpit).toHaveBeenCalledTimes(1)
  })

  it('loadDeviceWindow_shouldReloadInsteadOfUpdate_whenReopenedDuringTeardown', async () => {
    await loadDeviceWindow()
    await wrapper.get('.btn-secondary').trigger('click')
    await loadDeviceWindow()
    expect(sdk.updateDeviceWindow).not.toHaveBeenCalled()
    expect(sdk.loadDeviceWindow).toHaveBeenCalledTimes(1)
    teardown.resolve()
    await flushPromises()
    expect(sdk.loadDeviceWindow).toHaveBeenCalledTimes(2)
    expect(wrapper.get('.btn-primary').text()).toBe('更新设备')
  })

  it('loadCockpit_shouldUseLatestSelection_whenDeviceChangesWhileWaiting', async () => {
    await loadDeviceWindow()
    await router.push('/cockpit?gateway_sn=drone-b')
    await flushPromises()
    await router.push('/cockpit?gateway_sn=drone-c')
    await flushPromises()
    teardown.resolve()
    await flushPromises()
    expect(sdk.loadCockpit).toHaveBeenCalledTimes(1)
    expect(sdk.loadCockpit).toHaveBeenCalledWith('cockpit-app-container', {
      gateway_sn: 'drone-c', drone_sn: '',
    })
    expect(sdk.destroyCockpit).not.toHaveBeenCalled()
  })

  it('load_shouldRecover_whenPreviousSdkLoadRejectsAfterPageLeaves', async () => {
    vi.spyOn(console, 'warn').mockImplementation(() => {})
    sdk.loadDeviceWindow.mockImplementationOnce(async () => { await loading.promise; return [] })
    await loadDeviceWindow()
    await router.push('/cockpit?gateway_sn=drone-b')
    await flushPromises()
    loading.reject(new Error('load failed'))
    await flushPromises()
    expect(sdk.destroyDeviceWindow).toHaveBeenCalledTimes(1)
    teardown.resolve()
    await flushPromises()
    expect(sdk.loadCockpit).toHaveBeenCalledTimes(1)
    expect(sdk.loadMap).toHaveBeenCalledTimes(2)
  })

  it('inlineWindow_shouldWaitForClose_withoutOldCloseHidingReopenedWindow', async () => {
    await router.push('/cockpit')
    await flushPromises()
    wrapper.getComponent({ name: 'DeviceSelector' }).vm.$emit('device-window', 'drone-a', '')
    await flushPromises()
    expect(sdk.loadDeviceWindow).toHaveBeenCalledTimes(1)
    await wrapper.get('.dw-overlay-close').trigger('click')
    wrapper.getComponent({ name: 'DeviceSelector' }).vm.$emit('device-window', 'drone-b', '')
    await flushPromises()
    expect(sdk.loadDeviceWindow).toHaveBeenCalledTimes(1)
    teardown.resolve()
    await flushPromises()
    expect(sdk.loadDeviceWindow).toHaveBeenCalledTimes(2)
    expect(sdk.loadMap).toHaveBeenCalledTimes(2)
    expect(wrapper.find('.dw-overlay-close').exists()).toBe(true)
    expect(sdk.destroyCockpit).not.toHaveBeenCalled()
  })

  it('loadCockpit_shouldWait_whenRealSdkCockpitTeardownReturnsPromise', async () => {
    await router.push('/cockpit?gateway_sn=drone-a')
    await flushPromises()
    sdk.destroyCockpit.mockImplementationOnce(async () => {
      await teardown.promise
      document.getElementById('map-app-global')?.replaceChildren()
      return true
    })
    await router.push('/cockpit?gateway_sn=drone-b')
    await flushPromises()
    expect(sdk.loadCockpit).toHaveBeenCalledTimes(1)
    expect(sdk.loadMap).toHaveBeenCalledTimes(1)
    teardown.resolve()
    await flushPromises()
    expect(sdk.loadCockpit).toHaveBeenCalledTimes(2)
    expect(sdk.loadMap).toHaveBeenCalledTimes(2)
    expect(document.querySelector('#map-app-global canvas')).not.toBeNull()
  })

  it('loadDeviceWindow_shouldWait_whenRealSdkMapLoadReturnsPromise', async () => {
    sdk.loadMap.mockImplementationOnce(async () => { await loading.promise })
    await loadDeviceWindow()
    expect(sdk.loadDeviceWindow).not.toHaveBeenCalled()
    loading.resolve()
    await flushPromises()
    expect(sdk.loadDeviceWindow).toHaveBeenCalledTimes(1)
  })

  it('destroyMap_shouldCleanUp_whenPageLeavesBeforeComponentStarts', async () => {
    sdk.loadMap.mockImplementationOnce(async () => { await loading.promise })
    sdk.destroyDeviceWindow.mockReset().mockResolvedValue(false)
    await loadDeviceWindow()
    await router.push('/cockpit?gateway_sn=drone-b')
    await flushPromises()
    expect(sdk.loadCockpit).not.toHaveBeenCalled()
    loading.resolve()
    await flushPromises()
    expect(sdk.loadDeviceWindow).not.toHaveBeenCalled()
    expect(sdk.destroyMap).toHaveBeenCalledTimes(1)
    expect(sdk.loadCockpit).toHaveBeenCalledTimes(1)
    expect(sdk.loadMap).toHaveBeenCalledTimes(2)
  })
})
