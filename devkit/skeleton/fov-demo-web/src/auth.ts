// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

const AUTH_STORAGE_KEY = 'auth'
const TOKEN_STORAGE_KEY = 'x-user-token'
const LOGIN_PATH = '/login?redirect=/fov-demo/'

interface PersistedAuth {
  token?: string | null
}

/** 读取 skeleton 登录态中的 JWT。 */
export function getToken(): string | null {
  try {
    const stored = localStorage.getItem(AUTH_STORAGE_KEY)
    if (stored) {
      const parsed = JSON.parse(stored) as PersistedAuth
      if (parsed.token) {
        return parsed.token
      }
    }
  } catch {
    // ignore malformed auth payload
  }
  return localStorage.getItem(TOKEN_STORAGE_KEY)
}

/** 清理登录态。 */
export function clearToken(): void {
  localStorage.removeItem(AUTH_STORAGE_KEY)
  localStorage.removeItem(TOKEN_STORAGE_KEY)
}

/** 未登录时跳转 skeleton 登录页。 */
export function redirectToLogin(): void {
  window.location.assign(LOGIN_PATH)
}

/** 确保已登录，否则跳转登录页。 */
export function ensureLoggedIn(): boolean {
  if (getToken()) {
    return true
  }
  redirectToLogin()
  return false
}
