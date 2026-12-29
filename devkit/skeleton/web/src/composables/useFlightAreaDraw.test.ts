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
import { ref } from 'vue'

// --- Cesium Mock ---
function createCesiumMock() {
  const mockHandler = {
    setInputAction: vi.fn(),
    destroy: vi.fn(),
  }

  const mockEntities = {
    add: vi.fn((e) => e),
    remove: vi.fn(),
    removeAll: vi.fn(),
  }

  const mockDataSource = { entities: mockEntities }

  const Cesium = {
    ScreenSpaceEventHandler: vi.fn(function (_canvas: HTMLCanvasElement) { return mockHandler }),
    CustomDataSource: vi.fn(function () { return mockDataSource }),
    ScreenSpaceEventType: { LEFT_CLICK: 0, MOUSE_MOVE: 1, RIGHT_CLICK: 2 },
    Cartographic: {
      fromCartesian: (cart: { x: number; y: number }) => ({
        longitude: cart.x * 0.01,
        latitude: cart.y * 0.01,
      }),
      fromDegrees: (lng: number, lat: number) => ({ longitude: lng, latitude: lat }),
    },
    Math: {
      toDegrees: (rad: number) => rad * 100,
    },
    Cartesian3: {
      fromDegreesArray: (arr: number[]) => arr,
      fromDegrees: (lng: number, lat: number) => ({ lng, lat }),
    },
    HeightReference: { CLAMP_TO_GROUND: 1 },
    PolygonHierarchy: vi.fn(function (positions: unknown) { return { positions } }),
    Color: {
      fromCssColorString: () => ({ withAlpha: () => 'mockColor' }),
    },
    // vitest 5 要求可 new 的 mock 必须用 function 表达式（箭头函数不可构造）
    EllipsoidGeodesic: vi.fn().mockImplementation(function (this: { longitude: number; latitude: number }[] | unknown[], c1: { longitude: number; latitude: number }, c2: { longitude: number; latitude: number }) {
      return {
        surfaceDistance:
          Math.abs(c1.longitude - c2.longitude) * 111000 +
          Math.abs(c1.latitude - c2.latitude) * 111000,
      }
    }),
  }

  return { Cesium, mockHandler, mockDataSource }
}

function createFakeViewer() {
  return {
    scene: { canvas: document.createElement('canvas') },
    camera: {
      pickEllipsoid: vi.fn((pos: { x: number; y: number }) => ({ x: pos.x, y: pos.y, z: 0 })),
    },
    dataSources: {
      add: vi.fn(),
      remove: vi.fn(),
    },
  }
}

describe('useFlightAreaDraw', () => {
  let Cesium: ReturnType<typeof createCesiumMock>['Cesium']
  let mockHandler: ReturnType<typeof createCesiumMock>['mockHandler']
  let mockDataSource: ReturnType<typeof createCesiumMock>['mockDataSource']

  /** 手动驱动的 requestAnimationFrame 队列：id → 回调 */
  let frameQueue: Map<number, () => void>
  let nextFrameId: number

  /** 执行当前队列中所有待执行的动画帧回调（模拟浏览器渲染一帧） */
  function flushFrame(): void {
    const pending = [...frameQueue.values()]
    frameQueue.clear()
    pending.forEach((cb) => cb())
  }

  beforeEach(() => {
    vi.resetModules()
    frameQueue = new Map()
    nextFrameId = 1
    vi.stubGlobal('requestAnimationFrame', (cb: () => void) => {
      const id = nextFrameId++
      frameQueue.set(id, cb)
      return id
    })
    vi.stubGlobal('cancelAnimationFrame', (id: number) => { frameQueue.delete(id) })
    const mock = createCesiumMock()
    Cesium = mock.Cesium
    mockHandler = mock.mockHandler
    mockDataSource = mock.mockDataSource
    vi.stubGlobal('Cesium', Cesium)
  })

  async function loadComposable() {
    return await import('./useFlightAreaDraw')
  }

  it('viewer null → no handler created', async () => {
    const { useFlightAreaDraw } = await loadComposable()
    const viewer = ref(null)
    const { enterDrawMode } = useFlightAreaDraw(viewer as any)
    const onDone = vi.fn()
    enterDrawMode('polygon', onDone)
    expect(Cesium.ScreenSpaceEventHandler).not.toHaveBeenCalled()
  })

  it('polygon <3 points then contextmenu → onDone NOT called', async () => {
    const { useFlightAreaDraw } = await loadComposable()
    const fakeViewer = createFakeViewer()
    const viewer = ref(fakeViewer as any)
    const { enterDrawMode } = useFlightAreaDraw(viewer)
    const onDone = vi.fn()
    enterDrawMode('polygon', onDone)

    const { leftClick, rightClick } = getCallbacks()

    // Add only 2 points
    leftClick({ position: { x: 114, y: 22 } })
    leftClick({ position: { x: 115, y: 23 } })
    rightClick({})

    expect(onDone).not.toHaveBeenCalled()
  })

  it('polygon ≥3 points then contextmenu → onDone called with Polygon', async () => {
    const { useFlightAreaDraw } = await loadComposable()
    const fakeViewer = createFakeViewer()
    const viewer = ref(fakeViewer as any)
    const { enterDrawMode } = useFlightAreaDraw(viewer)
    const onDone = vi.fn()
    enterDrawMode('polygon', onDone)

    const { leftClick, rightClick } = getCallbacks()

    leftClick({ position: { x: 114, y: 22 } })
    leftClick({ position: { x: 115, y: 23 } })
    leftClick({ position: { x: 116, y: 22 } })
    rightClick({})

    expect(onDone).toHaveBeenCalledTimes(1)
    const geo = onDone.mock.calls[0][0]
    expect(geo.type).toBe('Polygon')
    expect(geo.coordinates[0].length).toBeGreaterThanOrEqual(4) // 3 points + closing
    expect(geo.coordinates[0][0]).toEqual(geo.coordinates[0][geo.coordinates[0].length - 1])
  })

  it('circle: 1st click sets center, 2nd click with radius≥5 → onDone', async () => {
    const { useFlightAreaDraw } = await loadComposable()
    const fakeViewer = createFakeViewer()
    const viewer = ref(fakeViewer as any)
    const { enterDrawMode } = useFlightAreaDraw(viewer)
    const onDone = vi.fn()
    enterDrawMode('circle', onDone)

    const leftClick = mockHandler.setInputAction.mock.calls[0][0]

    // 1st click: center
    leftClick({ position: { x: 114, y: 22 } })
    expect(onDone).not.toHaveBeenCalled()

    // 2nd click: edge (far enough for radius≥5)
    leftClick({ position: { x: 115, y: 22 } })
    expect(onDone).toHaveBeenCalledTimes(1)
    const geo = onDone.mock.calls[0][0]
    expect(geo.type).toBe('Circle')
    expect(geo.coordinates[0]).toBeCloseTo(114)
    expect(geo.coordinates[1]).toBeCloseTo(22)
    expect(geo.radius).toBeGreaterThanOrEqual(5)
  })

  it('circle: radius<5 resets center, does not call onDone', async () => {
    const { useFlightAreaDraw } = await loadComposable()
    const fakeViewer = createFakeViewer()
    const viewer = ref(fakeViewer as any)
    const { enterDrawMode } = useFlightAreaDraw(viewer)
    const onDone = vi.fn()
    enterDrawMode('circle', onDone)

    const leftClick = mockHandler.setInputAction.mock.calls[0][0]

    // Use very close points so distance < 5m
    // With our mock: distance = |lng1-lng2|*111000 + |lat1-lat2|*111000
    // x=100, y=100 → lng=100, lat=100; x=100, y=100 → same point → distance=0
    leftClick({ position: { x: 100, y: 100 } })
    leftClick({ position: { x: 100, y: 100 } }) // same point, radius=0

    expect(onDone).not.toHaveBeenCalled()
  })

  it('绘制状态右键时阻止浏览器原生右键菜单，退出绘制后恢复', async () => {
    const { useFlightAreaDraw } = await loadComposable()
    const fakeViewer = createFakeViewer()
    const viewer = ref(fakeViewer as any)
    const { enterDrawMode, cancelDraw } = useFlightAreaDraw(viewer)
    enterDrawMode('polygon', vi.fn())

    const duringDraw = new MouseEvent('contextmenu', { cancelable: true, bubbles: true })
    fakeViewer.scene.canvas.dispatchEvent(duringDraw)
    expect(duringDraw.defaultPrevented).toBe(true)

    cancelDraw()
    const afterDraw = new MouseEvent('contextmenu', { cancelable: true, bubbles: true })
    fakeViewer.scene.canvas.dispatchEvent(afterDraw)
    expect(afterDraw.defaultPrevented).toBe(false)
  })

  it.each(['polygon', 'polyline'] as const)(
    '%s: Windows 松开右键不能先打开弹窗，必须先拦截 contextmenu 再完成',
    async (shape) => {
      const { useFlightAreaDraw } = await loadComposable()
      const fakeViewer = createFakeViewer()
      // 测试替身仅实现绘制所需的 Viewer 接口。
      const viewer = ref(fakeViewer as unknown as Cesium.Viewer)
      const menu = new MouseEvent('contextmenu', { cancelable: true, bubbles: true })
      const dialog = document.createElement('div')
      let menuTarget: HTMLElement = fakeViewer.scene.canvas
      const onDone = vi.fn(() => {
        // 弹窗覆盖地图后，鼠标下的事件目标不再是 canvas。
        menuTarget = dialog
        expect(menu.defaultPrevented).toBe(true)
      })
      const { enterDrawMode, drawingShape, cancelDraw } = useFlightAreaDraw(viewer)
      enterDrawMode(shape, onDone)
      const { leftClick } = getCallbacks()
      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })
      leftClick({ position: { x: 116, y: 22 } })

      try {
        // Cesium 在 pointerup 时产生 RIGHT_CLICK，Windows 的 contextmenu 随后才到。
        const rightClick = mockHandler.setInputAction.mock.calls
          .find(([, type]) => type === Cesium.ScreenSpaceEventType.RIGHT_CLICK)?.[0]
        rightClick?.({})
        expect(onDone).not.toHaveBeenCalled()
        menuTarget.dispatchEvent(menu)

        expect(menu.defaultPrevented).toBe(true)
        expect(onDone).toHaveBeenCalledTimes(1)
        expect(drawingShape.value).toBeNull()
        const dialogMenu = new MouseEvent('contextmenu', { cancelable: true, bubbles: true })
        dialog.dispatchEvent(dialogMenu)
        expect(dialogMenu.defaultPrevented).toBe(false)
      } finally {
        cancelDraw()
      }
    },
  )

  it.each(['polygon', 'polyline'] as const)(
    '%s: contextmenu 先于松开右键到达时先阻止菜单，且只完成一次',
    async (shape) => {
      const { useFlightAreaDraw } = await loadComposable()
      const fakeViewer = createFakeViewer()
      // 测试替身仅实现绘制所需的 Viewer 接口。
      const viewer = ref(fakeViewer as unknown as Cesium.Viewer)
      const { enterDrawMode, drawingShape } = useFlightAreaDraw(viewer)
      const onDone = vi.fn()
      enterDrawMode(shape, onDone)
      const { leftClick } = getCallbacks()
      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })
      leftClick({ position: { x: 116, y: 22 } })

      const early = new MouseEvent('contextmenu', { cancelable: true, bubbles: true })
      fakeViewer.scene.canvas.dispatchEvent(early)
      expect(early.defaultPrevented).toBe(true)
      expect(onDone).not.toHaveBeenCalled()

      const rightClick = mockHandler.setInputAction.mock.calls
        .find(([, type]) => type === Cesium.ScreenSpaceEventType.RIGHT_CLICK)?.[0]
      rightClick?.({})
      expect(drawingShape.value).toBeNull()
      expect(mockHandler.destroy).toHaveBeenCalledTimes(1)
      const next = new MouseEvent('contextmenu', { cancelable: true, bubbles: true })
      fakeViewer.scene.canvas.dispatchEvent(next)
      expect(next.defaultPrevented).toBe(false)
      expect(onDone).toHaveBeenCalledTimes(1)
    },
  )

  it.each([false, true])('右键拖拽不完成，下一次按下（ctrlKey=%s）须清除旧菜单状态', async (ctrlKey) => {
    const { useFlightAreaDraw } = await loadComposable()
    const fakeViewer = createFakeViewer()
    // 测试替身仅实现绘制所需的 Viewer 接口。
    const viewer = ref(fakeViewer as unknown as Cesium.Viewer)
    const onDone = vi.fn()
    useFlightAreaDraw(viewer).enterDrawMode('polygon', onDone)
    const { leftClick } = getCallbacks()
    leftClick({ position: { x: 114, y: 22 } })
    leftClick({ position: { x: 115, y: 23 } })
    leftClick({ position: { x: 116, y: 22 } })
    const rightClick = mockHandler.setInputAction.mock.calls
      .find(([, type]) => type === Cesium.ScreenSpaceEventType.RIGHT_CLICK)?.[0]

    fakeViewer.scene.canvas.dispatchEvent(new MouseEvent('pointerdown', { button: 2 }))
    const dragMenu = new MouseEvent('contextmenu', { cancelable: true, bubbles: true })
    fakeViewer.scene.canvas.dispatchEvent(dragMenu)
    expect(dragMenu.defaultPrevented).toBe(true)
    expect(onDone).not.toHaveBeenCalled()

    // 即使按下时带 Ctrl、松开前释放 Ctrl，也必须等待本次菜单事件。
    fakeViewer.scene.canvas.dispatchEvent(new MouseEvent('pointerdown', { button: 2, ctrlKey }))
    rightClick?.({})
    expect(onDone).not.toHaveBeenCalled()
    const clickMenu = new MouseEvent('contextmenu', { cancelable: true, bubbles: true })
    fakeViewer.scene.canvas.dispatchEvent(clickMenu)
    expect(clickMenu.defaultPrevented).toBe(true)
    expect(onDone).toHaveBeenCalledTimes(1)
  })

  it('Esc 取消后立即移除 contextmenu 监听', async () => {
    const { useFlightAreaDraw } = await loadComposable()
    const fakeViewer = createFakeViewer()
    const viewer = ref(fakeViewer as any)
    const { enterDrawMode } = useFlightAreaDraw(viewer)
    enterDrawMode('polygon', vi.fn())

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    const afterCancel = new MouseEvent('contextmenu', { cancelable: true, bubbles: true })
    fakeViewer.scene.canvas.dispatchEvent(afterCancel)
    expect(afterCancel.defaultPrevented).toBe(false)
  })

  it('cancelDraw → handler.destroy called', async () => {
    const { useFlightAreaDraw } = await loadComposable()
    const fakeViewer = createFakeViewer()
    const viewer = ref(fakeViewer as any)
    const { enterDrawMode, cancelDraw } = useFlightAreaDraw(viewer)
    enterDrawMode('polygon', vi.fn())

    cancelDraw()
    expect(mockHandler.destroy).toHaveBeenCalled()
    expect(fakeViewer.dataSources.remove).toHaveBeenCalled()
  })

  it('Escape key cancels draw', async () => {
    const { useFlightAreaDraw } = await loadComposable()
    const fakeViewer = createFakeViewer()
    const viewer = ref(fakeViewer as any)
    const { enterDrawMode } = useFlightAreaDraw(viewer)
    enterDrawMode('polygon', vi.fn())

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    expect(mockHandler.destroy).toHaveBeenCalled()
  })
  /** 取出本次绘制的 Cesium 回调；右键同时派发原生 contextmenu。 */
  function getCallbacks() {
    const calls = mockHandler.setInputAction.mock.calls.slice(-3)
    const canvas = Cesium.ScreenSpaceEventHandler.mock.calls.at(-1)?.[0]
    if (!canvas) { throw new Error('绘制 canvas 尚未初始化') }
    return {
      leftClick: calls[0][0],
      mouseMove: calls[1][0],
      rightClick: (init: MouseEventInit = {}): void => {
        canvas.dispatchEvent(new MouseEvent('pointerdown', { button: 2 }))
        calls[2][0]({})
        canvas.dispatchEvent(new MouseEvent('contextmenu', { ...init, cancelable: true, bubbles: true }))
      },
    }
  }

  /** 统计 dataSource 上已添加的、带指定图形属性的 entity 个数 */
  function countAdded(key: 'point' | 'polyline' | 'polygon' | 'ellipse'): number {
    const add = mockDataSource.entities.add as ReturnType<typeof vi.fn>
    return add.mock.calls.filter((c) => (c[0] as Record<string, unknown>)[key] !== undefined).length
  }

  describe('绘制过程视觉反馈', () => {
    it('polygon: 每次左键点击都在落点添加顶点标记', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      useFlightAreaDraw(viewer).enterDrawMode('polygon', vi.fn())
      const { leftClick } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      expect(countAdded('point')).toBe(1)
      leftClick({ position: { x: 115, y: 23 } })
      expect(countAdded('point')).toBe(2)
    })

    it('polygon: 只有 1 个点时移动鼠标 → 画折线，不画零面积多边形', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      useFlightAreaDraw(viewer).enterDrawMode('polygon', vi.fn())
      const { leftClick, mouseMove } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      mouseMove({ endPosition: { x: 115, y: 23 } })
      flushFrame()

      expect(countAdded('polyline')).toBe(1)
      expect(countAdded('polygon')).toBe(0)
    })

    it('polygon: 已有 2 个点时移动鼠标 → 同时画填充多边形和轮廓折线', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      useFlightAreaDraw(viewer).enterDrawMode('polygon', vi.fn())
      const { leftClick, mouseMove } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })
      mouseMove({ endPosition: { x: 116, y: 22 } })
      flushFrame()

      expect(countAdded('polygon')).toBe(1)
      expect(countAdded('polyline')).toBe(1)
    })

    it('polygon: 再次移动鼠标会移除上一帧预览，避免残影堆积', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      useFlightAreaDraw(viewer).enterDrawMode('polygon', vi.fn())
      const { leftClick, mouseMove } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })
      mouseMove({ endPosition: { x: 116, y: 22 } })
      flushFrame()
      mouseMove({ endPosition: { x: 117, y: 22 } })
      flushFrame()

      // 第二次移动移除第一次的 polygon + polyline 两个预览 entity
      expect(mockDataSource.entities.remove).toHaveBeenCalledTimes(2)
    })

    it('polygon: 同一帧内多次移动鼠标只重建一次预览，使用最新光标位置', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      useFlightAreaDraw(viewer).enterDrawMode('polygon', vi.fn())
      const { leftClick, mouseMove } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })
      mouseMove({ endPosition: { x: 116, y: 22 } })
      mouseMove({ endPosition: { x: 117, y: 22 } })
      mouseMove({ endPosition: { x: 118, y: 22 } })
      expect(countAdded('polygon')).toBe(0)

      flushFrame()

      expect(countAdded('polygon')).toBe(1)
      expect(countAdded('polyline')).toBe(1)
      expect(mockDataSource.entities.remove).not.toHaveBeenCalled()
    })

    it('polygon: 退出绘制后不再执行待刷新的预览', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      const { enterDrawMode, cancelDraw } = useFlightAreaDraw(viewer)
      enterDrawMode('polygon', vi.fn())
      const { leftClick, mouseMove } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })
      mouseMove({ endPosition: { x: 116, y: 22 } })
      cancelDraw()
      flushFrame()

      expect(countAdded('polygon')).toBe(0)
      expect(countAdded('polyline')).toBe(0)
    })

    it('circle: 第一次点击添加圆心标记', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      useFlightAreaDraw(viewer).enterDrawMode('circle', vi.fn())
      const { leftClick } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })

      expect(countAdded('point')).toBe(1)
    })

    it('circle: 选定圆心后移动鼠标 → 画圆形填充 + 轮廓折线', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      useFlightAreaDraw(viewer).enterDrawMode('circle', vi.fn())
      const { leftClick, mouseMove } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      mouseMove({ endPosition: { x: 115, y: 22 } })
      flushFrame()

      expect(countAdded('ellipse')).toBe(1)
      expect(countAdded('polyline')).toBeGreaterThanOrEqual(1)
    })

    it('circle: 半径过小重置圆心时，一并清除圆心标记和预览', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      useFlightAreaDraw(viewer).enterDrawMode('circle', vi.fn())
      const { leftClick } = getCallbacks()

      leftClick({ position: { x: 100, y: 100 } })
      leftClick({ position: { x: 100, y: 100 } })

      expect(mockDataSource.entities.remove).toHaveBeenCalled()
    })
  })

  describe('绘制状态与光标', () => {
    it('drawingShape: 进入绘制为对应形状，取消/完成/Esc 后回到 null', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      const { enterDrawMode, cancelDraw, drawingShape } = useFlightAreaDraw(viewer)
      expect(drawingShape.value).toBeNull()

      enterDrawMode('polygon', vi.fn())
      expect(drawingShape.value).toBe('polygon')
      cancelDraw()
      expect(drawingShape.value).toBeNull()

      enterDrawMode('circle', vi.fn())
      expect(drawingShape.value).toBe('circle')
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
      expect(drawingShape.value).toBeNull()

      enterDrawMode('polygon', vi.fn())
      const { leftClick, rightClick } = getCallbacks()
      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })
      leftClick({ position: { x: 116, y: 22 } })
      rightClick({})
      expect(drawingShape.value).toBeNull()
    })

    it('viewer 未就绪时不进入绘制状态', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const { enterDrawMode, drawingShape } = useFlightAreaDraw(ref(null) as any)
      enterDrawMode('polygon', vi.fn())
      expect(drawingShape.value).toBeNull()
    })

    it('绘制中地图光标为十字准星，退出后恢复', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const fakeViewer = createFakeViewer()
      const { enterDrawMode, cancelDraw } = useFlightAreaDraw(ref(fakeViewer as any))

      enterDrawMode('polygon', vi.fn())
      expect(fakeViewer.scene.canvas.style.cursor).toBe('crosshair')
      cancelDraw()
      expect(fakeViewer.scene.canvas.style.cursor).toBe('')
    })
  })
  describe('不依赖右键的完成方式', () => {
    /** 依次点击 3 个顶点，构成三角形 */
    function clickTriangle(leftClick: (e: unknown) => void): void {
      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })
      leftClick({ position: { x: 116, y: 22 } })
    }

    it('finishDraw: 多边形已有 3 个点 → 完成绘制并回调 Polygon', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      const { enterDrawMode, finishDraw } = useFlightAreaDraw(viewer)
      const onDone = vi.fn()
      enterDrawMode('polygon', onDone)
      clickTriangle(getCallbacks().leftClick)

      expect(finishDraw()).toBe(true)
      expect(onDone).toHaveBeenCalledTimes(1)
      expect(onDone.mock.calls[0][0].type).toBe('Polygon')
    })

    it('finishDraw: 顶点不足 3 个 → 返回 false，不回调，仍处于绘制状态', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      const { enterDrawMode, finishDraw, drawingShape } = useFlightAreaDraw(viewer)
      const onDone = vi.fn()
      enterDrawMode('polygon', onDone)
      getCallbacks().leftClick({ position: { x: 114, y: 22 } })

      expect(finishDraw()).toBe(false)
      expect(onDone).not.toHaveBeenCalled()
      expect(drawingShape.value).toBe('polygon')
    })

    it('finishDraw: 未处于绘制状态 → 返回 false', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const { finishDraw } = useFlightAreaDraw(ref(createFakeViewer() as any))
      expect(finishDraw()).toBe(false)
    })

    it('Enter 键完成多边形绘制', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      const onDone = vi.fn()
      useFlightAreaDraw(viewer).enterDrawMode('polygon', onDone)
      clickTriangle(getCallbacks().leftClick)

      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))

      expect(onDone).toHaveBeenCalledTimes(1)
    })

    it('圆形模式下 Enter 键无效（需点第二下确定半径）', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      const onDone = vi.fn()
      const { enterDrawMode, drawingShape } = useFlightAreaDraw(viewer)
      enterDrawMode('circle', onDone)
      getCallbacks().leftClick({ position: { x: 114, y: 22 } })

      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))

      expect(onDone).not.toHaveBeenCalled()
      expect(drawingShape.value).toBe('circle')
    })

    it('drawPointCount: 随点击递增，完成/取消后归零', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      const { enterDrawMode, cancelDraw, drawPointCount } = useFlightAreaDraw(viewer)
      expect(drawPointCount.value).toBe(0)

      enterDrawMode('polygon', vi.fn())
      const { leftClick } = getCallbacks()
      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })
      expect(drawPointCount.value).toBe(2)

      cancelDraw()
      expect(drawPointCount.value).toBe(0)
    })
  })

  describe('折线绘制（禁降区）', () => {
    it('polyline: 每次左键点击添加顶点标记并更新顶点数', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      const { enterDrawMode, drawPointCount, drawingShape } = useFlightAreaDraw(viewer)
      enterDrawMode('polyline', vi.fn())
      const { leftClick } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })

      expect(countAdded('point')).toBe(2)
      expect(drawPointCount.value).toBe(2)
      expect(drawingShape.value).toBe('polyline')
    })

    it('polyline: 移动鼠标只画轮廓折线，不画填充面', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      useFlightAreaDraw(viewer).enterDrawMode('polyline', vi.fn())
      const { leftClick, mouseMove } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })
      mouseMove({ endPosition: { x: 116, y: 22 } })
      flushFrame()

      expect(countAdded('polyline')).toBe(1)
      expect(countAdded('polygon')).toBe(0)
      // 预览路径为「已有顶点 + 光标」，不闭合
      const polylineCall = mockDataSource.entities.add.mock.calls
        .map((c) => c[0] as { polyline?: { positions: number[] } })
        .find((e) => e.polyline)
      const expected = [114, 22, 115, 23, 116, 22]
      const positions = polylineCall!.polyline!.positions
      expect(positions).toHaveLength(expected.length)
      expected.forEach((v, i) => expect(positions[i]).toBeCloseTo(v))
    })

    it('polyline: 只有 1 个点时右键 → 不完成', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      const onDone = vi.fn()
      useFlightAreaDraw(viewer).enterDrawMode('polyline', onDone)
      const { leftClick, rightClick } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      rightClick({})

      expect(onDone).not.toHaveBeenCalled()
    })

    it('polyline: 2 个点时右键 → 回调 Polyline（三层坐标，不闭合）', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      const onDone = vi.fn()
      const { enterDrawMode, drawingShape } = useFlightAreaDraw(viewer)
      enterDrawMode('polyline', onDone)
      const { leftClick, rightClick } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      leftClick({ position: { x: 115, y: 23 } })
      rightClick({})

      expect(onDone).toHaveBeenCalledTimes(1)
      const geo = onDone.mock.calls[0][0]
      expect(geo.type).toBe('Polyline')
      // 一条线、2 个顶点、首尾不闭合
      expect(geo.coordinates).toHaveLength(1)
      expect(geo.coordinates[0]).toHaveLength(2)
      expect(geo.coordinates[0][0][0]).toBeCloseTo(114)
      expect(geo.coordinates[0][0][1]).toBeCloseTo(22)
      expect(geo.coordinates[0][1][0]).toBeCloseTo(115)
      expect(geo.coordinates[0][1][1]).toBeCloseTo(23)
      expect(drawingShape.value).toBeNull()
    })

    it('polyline: finishDraw / Enter 可完成，顶点不足返回 false', async () => {
      const { useFlightAreaDraw } = await loadComposable()
      const viewer = ref(createFakeViewer() as any)
      const onDone = vi.fn()
      const { enterDrawMode, finishDraw } = useFlightAreaDraw(viewer)
      enterDrawMode('polyline', onDone)
      const { leftClick } = getCallbacks()

      leftClick({ position: { x: 114, y: 22 } })
      expect(finishDraw()).toBe(false)

      leftClick({ position: { x: 115, y: 23 } })
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))

      expect(onDone).toHaveBeenCalledTimes(1)
      expect(onDone.mock.calls[0][0].type).toBe('Polyline')
    })
  })
})
