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

import { ref, type Ref } from 'vue'
import type { DrawnGeometry } from '@/types/flightArea'

export type DrawShape = 'polygon' | 'circle' | 'polyline'

type LngLat = [number, number]

const MIN_POLYGON_POINTS = 3
/** 折线至少需要的顶点数（禁降区） */
const MIN_POLYLINE_POINTS = 2
/** 预览填充至少需要的顶点数：只有 1 个点时多边形面积为 0，改画折线 */
const MIN_FILL_POINTS = 2
const MIN_CIRCLE_RADIUS = 5

const PREVIEW_COLOR = '#58a6ff'
const VERTEX_COLOR = '#ffffff'
const PREVIEW_FILL_ALPHA = 0.3
const PREVIEW_LINE_WIDTH = 3
const VERTEX_PIXEL_SIZE = 10
const VERTEX_OUTLINE_WIDTH = 3
const DRAW_CURSOR = 'crosshair'

/** 圆形轮廓折线的分段数，64 段肉眼已是平滑圆 */
const CIRCLE_RING_SEGMENTS = 64
/** 地球赤道半径（米），仅用于圆形预览轮廓的近似计算，不参与最终几何 */
const EARTH_RADIUS_M = 6378137
const DEGREES_PER_RADIAN = 180 / Math.PI

/** 经纬度数组 → Cesium 笛卡尔坐标数组 */
function toPositions(points: LngLat[]): Cesium.Cartesian3[] {
  return Cesium.Cartesian3.fromDegreesArray(points.flatMap((p) => [p[0], p[1]]))
}

/** 在落点添加顶点/圆心标记：白点 + 蓝描边，贴地且不被地形遮挡 */
function addVertexMarker(ds: Cesium.CustomDataSource, lngLat: LngLat): Cesium.Entity {
  return ds.entities.add({
    position: Cesium.Cartesian3.fromDegrees(lngLat[0], lngLat[1]),
    point: {
      pixelSize: VERTEX_PIXEL_SIZE,
      color: Cesium.Color.fromCssColorString(VERTEX_COLOR),
      outlineColor: Cesium.Color.fromCssColorString(PREVIEW_COLOR),
      outlineWidth: VERTEX_OUTLINE_WIDTH,
      heightReference: Cesium.HeightReference.CLAMP_TO_GROUND,
      disableDepthTestDistance: Number.POSITIVE_INFINITY,
    },
  })
}

/**
 * 添加不透明的贴地轮廓折线。
 * 贴地的填充面不支持 outline，单靠 30% 透明填充在卫星图上几乎看不见，所以轮廓单独用折线画。
 */
function addOutline(ds: Cesium.CustomDataSource, points: LngLat[]): Cesium.Entity {
  return ds.entities.add({
    polyline: {
      positions: toPositions(points),
      width: PREVIEW_LINE_WIDTH,
      material: Cesium.Color.fromCssColorString(PREVIEW_COLOR),
      clampToGround: true,
    },
  })
}

/** 添加半透明填充面（多边形 / 圆形共用的填充色） */
function previewFillMaterial(): Cesium.Color {
  return Cesium.Color.fromCssColorString(PREVIEW_COLOR).withAlpha(PREVIEW_FILL_ALPHA)
}

/**
 * 用球面近似生成圆形轮廓点，仅用于绘制预览。
 *
 * @param center 圆心经纬度
 * @param radius 半径（米）
 * @return 首尾闭合的轮廓点
 */
function buildCircleRing(center: LngLat, radius: number): LngLat[] {
  const latRad = center[1] / DEGREES_PER_RADIAN
  const ring: LngLat[] = []
  for (let i = 0; i <= CIRCLE_RING_SEGMENTS; i++) {
    const theta = (2 * Math.PI * i) / CIRCLE_RING_SEGMENTS
    const dEast = radius * Math.sin(theta)
    const dNorth = radius * Math.cos(theta)
    ring.push([
      center[0] + (dEast / (EARTH_RADIUS_M * Math.cos(latRad))) * DEGREES_PER_RADIAN,
      center[1] + (dNorth / EARTH_RADIUS_M) * DEGREES_PER_RADIAN,
    ])
  }
  return ring
}

/** 移除一组预览 entity */
function removeEntities(ds: Cesium.CustomDataSource, entities: Cesium.Entity[]): void {
  entities.forEach((e) => ds.entities.remove(e))
}

/**
 * 空域区域绘制 composable。
 *
 * @param viewer Cesium Viewer 引用
 * @return enterDrawMode 进入绘制、cancelDraw 取消绘制、finishDraw 主动完成多边形/折线绘制、
 *         drawingShape 当前绘制形状（非绘制态为 null）、drawPointCount 多边形/折线已添加的顶点数
 */
export function useFlightAreaDraw(viewer: Ref<Cesium.Viewer | null>) {
  let handler: Cesium.ScreenSpaceEventHandler | null = null
  let dataSource: Cesium.CustomDataSource | null = null
  let keyListener: ((e: KeyboardEvent) => void) | null = null
  /** 当前多边形/折线的「完成」动作，圆形或非绘制态为 null */
  let finishCurrent: (() => boolean) | null = null
  let drawCanvas: HTMLCanvasElement | null = null
  let contextMenuListener: ((e: Event) => void) | null = null
  let pointerDownListener: (() => void) | null = null
  /** 待执行的预览刷新任务 id（requestAnimationFrame），null 表示当前帧无待刷新 */
  let pendingFrameId: number | null = null
  /** 本帧内最新的预览刷新任务：同一帧内多次 MOUSE_MOVE 只保留最后一次 */
  let latestPreviewTask: (() => void) | null = null

  /** 当前绘制形状，供界面展示操作提示 */
  const drawingShape = ref<DrawShape | null>(null)
  /** 多边形/折线已添加的顶点数，供界面决定「完成」按钮是否可用 */
  const drawPointCount = ref(0)

  /**
   * 将预览刷新合并到每帧最多一次。
   * 鼠标事件频率高于渲染帧率，每次都重建贴地几何（填充面 + 折线）会造成明显卡顿。
   *
   * @param task 预览刷新任务，同一帧内后调度的覆盖先调度的
   */
  function schedulePreview(task: () => void): void {
    latestPreviewTask = task
    if (pendingFrameId !== null) { return }
    pendingFrameId = requestAnimationFrame(() => {
      pendingFrameId = null
      const current = latestPreviewTask
      latestPreviewTask = null
      current?.()
    })
  }

  function cleanupDraw(): void {
    if (pendingFrameId !== null) { cancelAnimationFrame(pendingFrameId); pendingFrameId = null }
    latestPreviewTask = null
    if (handler) { handler.destroy(); handler = null }
    const v = viewer.value
    if (dataSource && v) { v.dataSources.remove(dataSource, true); dataSource = null }
    if (keyListener) { document.removeEventListener('keydown', keyListener); keyListener = null }
    if (drawCanvas) {
      drawCanvas.style.cursor = ''
      if (contextMenuListener) {
        drawCanvas.removeEventListener('contextmenu', contextMenuListener)
      }
      if (pointerDownListener) {
        drawCanvas.removeEventListener('pointerdown', pointerDownListener)
      }
    }
    drawCanvas = null
    contextMenuListener = null
    pointerDownListener = null
    finishCurrent = null
    drawPointCount.value = 0
    drawingShape.value = null
  }

  function cancelDraw(): void { cleanupDraw() }

  /**
   * 主动完成当前多边形/折线绘制（不依赖右键，供「完成」按钮 / Enter 键调用）。
   *
   * @return 是否成功完成；圆形/非绘制态或顶点不足（多边形 3 个、折线 2 个）时返回 false
   */
  function finishDraw(): boolean {
    return finishCurrent ? finishCurrent() : false
  }

  function enterDrawMode(shape: DrawShape, onDone: (g: DrawnGeometry) => void): void {
    const v = viewer.value
    if (!v) { console.warn('[useFlightAreaDraw] viewer 未就绪'); return }
    cleanupDraw()
    dataSource = new Cesium.CustomDataSource('fh-draw')
    v.dataSources.add(dataSource)
    handler = new Cesium.ScreenSpaceEventHandler(v.scene.canvas)
    if (shape === 'polygon') drawPolygon(handler, dataSource, onDone)
    else if (shape === 'polyline') drawPolyline(handler, dataSource, onDone)
    else drawCircle(handler, dataSource, onDone)
    keyListener = (e: KeyboardEvent) => {
      if (e.key === 'Escape') cancelDraw()
      else if (e.key === 'Enter') finishDraw()
    }
    document.addEventListener('keydown', keyListener)
    // Windows 的 contextmenu 晚于 Cesium RIGHT_CLICK；若先弹窗，菜单事件会落到弹窗而非 canvas。
    // 等到菜单已拦截且 Cesium 确认是点击后再完成，保留右键拖拽/修饰键的地图操作。
    let rightClicked = false
    let contextMenuPrevented = false
    const finishRightClick = (): void => {
      if (!rightClicked || !contextMenuPrevented) { return }
      rightClicked = false
      contextMenuPrevented = false
      finishDraw()
    }
    // 原生 pointerdown 不按修饰键分组，避免 Ctrl 等修饰键变化时沿用上次手势状态。
    pointerDownListener = () => {
      rightClicked = false
      contextMenuPrevented = false
    }
    handler.setInputAction(() => {
      rightClicked = true
      finishRightClick()
    }, Cesium.ScreenSpaceEventType.RIGHT_CLICK)
    contextMenuListener = (e: Event) => {
      e.preventDefault()
      contextMenuPrevented = true
      finishRightClick()
    }
    drawCanvas = v.scene.canvas
    drawCanvas.addEventListener('pointerdown', pointerDownListener)
    drawCanvas.addEventListener('contextmenu', contextMenuListener)
    drawCanvas.style.cursor = DRAW_CURSOR
    drawingShape.value = shape
  }

  function pickLngLat(v: Cesium.Viewer, windowPosition: Cesium.Cartesian2): LngLat | null {
    const cartesian = v.camera.pickEllipsoid(windowPosition)
    if (!cartesian) return null
    const carto = Cesium.Cartographic.fromCartesian(cartesian)
    return [Cesium.Math.toDegrees(carto.longitude), Cesium.Math.toDegrees(carto.latitude)]
  }

  function groundDistance(lngLat1: LngLat, lngLat2: LngLat): number {
    const c1 = Cesium.Cartographic.fromDegrees(lngLat1[0], lngLat1[1])
    const c2 = Cesium.Cartographic.fromDegrees(lngLat2[0], lngLat2[1])
    const geodesic = new Cesium.EllipsoidGeodesic(c1, c2)
    return geodesic.surfaceDistance
  }

  /**
   * 拾取点击位置并追加为顶点（多边形 / 折线共用）：写入 points、更新顶点数、添加顶点标记。
   *
   * @return 是否成功添加；点击位置拾取不到地表时返回 false
   */
  function pickAndAddVertex(
    ds: Cesium.CustomDataSource,
    points: LngLat[],
    position: Cesium.Cartesian2,
  ): boolean {
    const lngLat = pickLngLat(viewer.value!, position)
    if (!lngLat) return false
    points.push(lngLat)
    drawPointCount.value = points.length
    addVertexMarker(ds, lngLat)
    return true
  }

  /**
   * 渲染多边形预览：已有顶点 + 光标位置。
   * 至少 2 个顶点才画填充面（1 个点时面积为 0 不可见），轮廓折线始终绘制。
   */
  function renderPolygonPreview(ds: Cesium.CustomDataSource, points: LngLat[], cursor: LngLat): Cesium.Entity[] {
    const entities: Cesium.Entity[] = []
    const closed = points.length >= MIN_FILL_POINTS
    const path: LngLat[] = closed ? [...points, cursor, points[0]] : [...points, cursor]
    if (closed) {
      entities.push(ds.entities.add({
        polygon: {
          hierarchy: new Cesium.PolygonHierarchy(toPositions([...points, cursor, points[0]])),
          material: previewFillMaterial(),
        },
      }))
    }
    entities.push(addOutline(ds, path))
    return entities
  }

  function drawPolygon(
    h: Cesium.ScreenSpaceEventHandler,
    ds: Cesium.CustomDataSource,
    onDone: (g: DrawnGeometry) => void,
  ): void {
    const v = viewer.value!
    const points: LngLat[] = []
    let previewEntities: Cesium.Entity[] = []

    h.setInputAction((evt: { position: Cesium.Cartesian2 }) => {
      pickAndAddVertex(ds, points, evt.position)
    }, Cesium.ScreenSpaceEventType.LEFT_CLICK)

    h.setInputAction((evt: { endPosition: Cesium.Cartesian2 }) => {
      if (points.length === 0) return
      schedulePreview(() => {
        const lngLat = pickLngLat(v, evt.endPosition)
        if (!lngLat) return
        removeEntities(ds, previewEntities)
        previewEntities = renderPolygonPreview(ds, points, lngLat)
      })
    }, Cesium.ScreenSpaceEventType.MOUSE_MOVE)

    /** 完成多边形：顶点不足时返回 false 且保持绘制状态 */
    const finish = (): boolean => {
      if (points.length < MIN_POLYGON_POINTS) {
        console.warn(
          `[useFlightAreaDraw] 多边形至少需要 ${MIN_POLYGON_POINTS} 个点，当前 ${points.length}`,
        )
        return false
      }
      const isClosed = points[0][0] === points[points.length - 1][0]
        && points[0][1] === points[points.length - 1][1]
      const ring = isClosed ? points : [...points, points[0]]
      const coordinates = [ring.map(p => [p[0], p[1]])]
      cleanupDraw()
      onDone({ type: 'Polygon', coordinates })
      return true
    }
    finishCurrent = finish
  }

  /**
   * 折线绘制（禁降区）：左键加点，移动鼠标预览「已有顶点 + 光标」的轮廓（不闭合、无填充），
   * 右键 / Enter / 「完成」按钮在 ≥ 2 个顶点时完成。
   */
  function drawPolyline(
    h: Cesium.ScreenSpaceEventHandler,
    ds: Cesium.CustomDataSource,
    onDone: (g: DrawnGeometry) => void,
  ): void {
    const v = viewer.value!
    const points: LngLat[] = []
    let previewEntities: Cesium.Entity[] = []

    h.setInputAction((evt: { position: Cesium.Cartesian2 }) => {
      pickAndAddVertex(ds, points, evt.position)
    }, Cesium.ScreenSpaceEventType.LEFT_CLICK)

    h.setInputAction((evt: { endPosition: Cesium.Cartesian2 }) => {
      if (points.length === 0) return
      schedulePreview(() => {
        const lngLat = pickLngLat(v, evt.endPosition)
        if (!lngLat) return
        removeEntities(ds, previewEntities)
        previewEntities = [addOutline(ds, [...points, lngLat])]
      })
    }, Cesium.ScreenSpaceEventType.MOUSE_MOVE)

    /** 完成折线：顶点不足时返回 false 且保持绘制状态 */
    const finish = (): boolean => {
      if (points.length < MIN_POLYLINE_POINTS) {
        console.warn(
          `[useFlightAreaDraw] 折线至少需要 ${MIN_POLYLINE_POINTS} 个点，当前 ${points.length}`,
        )
        return false
      }
      const coordinates = [points.map(p => [p[0], p[1]])]
      cleanupDraw()
      onDone({ type: 'Polyline', coordinates })
      return true
    }
    finishCurrent = finish
  }

  /** 渲染圆形预览：半透明填充 + 不透明轮廓折线 */
  function renderCirclePreview(ds: Cesium.CustomDataSource, center: LngLat, radius: number): Cesium.Entity[] {
    const fill = ds.entities.add({
      position: Cesium.Cartesian3.fromDegrees(center[0], center[1]),
      ellipse: {
        semiMajorAxis: radius,
        semiMinorAxis: radius,
        material: previewFillMaterial(),
      },
    })
    return [fill, addOutline(ds, buildCircleRing(center, radius))]
  }

  function drawCircle(
    h: Cesium.ScreenSpaceEventHandler,
    ds: Cesium.CustomDataSource,
    onDone: (g: DrawnGeometry) => void,
  ): void {
    const v = viewer.value!
    let center: LngLat | null = null
    let centerMarker: Cesium.Entity | null = null
    let previewEntities: Cesium.Entity[] = []

    /** 重置圆心：清除圆心标记和预览，回到「选圆心」状态 */
    const resetCenter = (): void => {
      removeEntities(ds, previewEntities)
      previewEntities = []
      if (centerMarker) { ds.entities.remove(centerMarker); centerMarker = null }
      center = null
    }

    h.setInputAction((evt: { position: Cesium.Cartesian2 }) => {
      const lngLat = pickLngLat(v, evt.position)
      if (!lngLat) return
      if (!center) {
        center = lngLat
        centerMarker = addVertexMarker(ds, lngLat)
        return
      }
      const radius = groundDistance(center, lngLat)
      if (radius < MIN_CIRCLE_RADIUS) {
        console.warn(
          `[useFlightAreaDraw] 圆形半径过小（${radius.toFixed(1)}m < ${MIN_CIRCLE_RADIUS}m），重新选择圆心`,
        )
        resetCenter()
        return
      }
      cleanupDraw()
      onDone({ type: 'Circle', coordinates: [center[0], center[1]], radius })
    }, Cesium.ScreenSpaceEventType.LEFT_CLICK)

    h.setInputAction((evt: { endPosition: Cesium.Cartesian2 }) => {
      if (!center) return
      schedulePreview(() => {
        if (!center) return
        const lngLat = pickLngLat(v, evt.endPosition)
        if (!lngLat) return
        removeEntities(ds, previewEntities)
        previewEntities = renderCirclePreview(ds, center, groundDistance(center, lngLat))
      })
    }, Cesium.ScreenSpaceEventType.MOUSE_MOVE)
  }

  return { enterDrawMode, cancelDraw, finishDraw, drawingShape, drawPointCount }
}
