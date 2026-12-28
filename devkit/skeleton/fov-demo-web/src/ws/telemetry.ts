// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

import { getToken } from '@/auth'

export interface TelemetryMessage {
  uuid: string
  /** mqtt_osd | drc_camera | sei | payload_range */
  type: 'mqtt_osd' | 'drc_camera' | 'sei' | 'payload_range'
  ts: number
  gatewaySn: string
  /** mqtt_osd 子字段，如 location / attitude / gimbalAttitude */
  field?: string
  data: Record<string, unknown>
}

type Handler = (msg: TelemetryMessage) => void

let ws: WebSocket | null = null
const handlers = new Set<Handler>()

const WS_BASE = '/pf-devkit/ai-plugin/skeleton/api/fov-demo/v1/ws/telemetry'

/** 与 REST 同源；WS 无法自定义 header，JWT 通过 query token 传递。 */
function wsUrl() {
  const proto = location.protocol === 'https:' ? 'wss' : 'ws'
  const token = getToken()
  const query = token ? `?token=${encodeURIComponent(token)}` : ''
  return `${proto}://${location.host}${WS_BASE}${query}`
}

function attachHandlers(socket: WebSocket) {
  socket.onmessage = (ev) => {
    try {
      const msg = JSON.parse(ev.data) as TelemetryMessage
      handlers.forEach((h) => h(msg))
    } catch {
      /* ignore */
    }
  }
  socket.onclose = () => {
    if (ws === socket) ws = null
  }
}

export function connectTelemetry(onMessage: Handler): Promise<void> {
  handlers.add(onMessage)
  if (ws?.readyState === WebSocket.OPEN) {
    return Promise.resolve()
  }
  if (ws?.readyState === WebSocket.CONNECTING) {
    return new Promise((resolve, reject) => {
      ws!.addEventListener('open', () => resolve(), { once: true })
      ws!.addEventListener('error', () => reject(new Error('WebSocket 连接失败')), { once: true })
    })
  }
  return new Promise((resolve, reject) => {
    const socket = new WebSocket(wsUrl())
    ws = socket
    attachHandlers(socket)
    socket.addEventListener('open', () => resolve(), { once: true })
    socket.addEventListener('error', () => reject(new Error('WebSocket 连接失败')), { once: true })
  })
}

export function disconnectTelemetry(onMessage?: Handler) {
  if (onMessage) handlers.delete(onMessage)
  if (handlers.size === 0 && ws) {
    ws.close()
    ws = null
  }
}

export function isWsOpen() {
  return ws?.readyState === WebSocket.OPEN
}
