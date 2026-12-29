// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

import axios from 'axios'
import { clearToken, getToken, redirectToLogin } from '@/auth'

export interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

const API_BASE = '/pf-devkit/ai-plugin/skeleton/api/fov-demo/v1'

/** Axios 实例：同源 Cookie + Bearer JWT。 */
const client = axios.create({
  baseURL: API_BASE,
  withCredentials: true,
  timeout: 30000,
})

client.interceptors.request.use((config) => {
  const token = getToken()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

let initInFlight: Promise<void> | null = null

/** POST /session/init — 后端初始化 FHSDK 并标记会话就绪 */
export async function ensureSessionInitialized(): Promise<void> {
  if (!initInFlight) {
    initInFlight = client.post<ApiResponse<void>>('/session/init').then(() => undefined).finally(() => {
      initInFlight = null
    })
  }
  return initInFlight
}

client.interceptors.response.use(
  (res) => res,
  async (error) => {
    if (axios.isAxiosError(error) && error.response?.status === 401) {
      clearToken()
      redirectToLogin()
      return Promise.reject(error)
    }
    const config = error.config as (typeof error.config & { __sessionRetried?: boolean }) | undefined
    if (
      axios.isAxiosError(error)
      && error.response?.status === 409
      && config
      && !config.__sessionRetried
      && config.url !== '/session/init'
    ) {
      const msg = (error.response.data as ApiResponse<unknown> | undefined)?.message ?? ''
      if (msg.includes('session not initialized')) {
        config.__sessionRetried = true
        await ensureSessionInitialized()
        return client.request(config)
      }
    }
    return Promise.reject(error)
  },
)

export function formatApiError(e: unknown): string {
  if (axios.isAxiosError(e)) {
    const msg = e.response?.data?.message
    if (typeof msg === 'string' && msg) return msg
    if (e.response?.status) return `HTTP ${e.response.status}`
  }
  if (e instanceof Error) return e.message
  return String(e)
}

export default client
