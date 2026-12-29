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

import { getToken } from '@/api/auth'
import { API_BASE } from '@/api/baseUrl'

/** 鉴权 token 的 query 参数名（与后端 JwtAuthenticationProvider 一致） */
const TOKEN_QUERY_PARAM = 'token'

/**
 * 把后端返回的重建媒体代理路径转换为浏览器可直接访问的地址（HYAPP-220269）。
 *
 * 后端返回的是不带部署前缀的相对路径（如 `/api/v1/terra/media/report/{taskId}`），
 * 且用于 `<a href>` / `<img src>` 时浏览器无法携带 Authorization 头，需要：
 * 1. 补上网关前缀 {@link API_BASE}，否则请求会落到前端静态站点，返回 index.html（页面空白）；
 * 2. 以 query 参数 `token` 携带登录态，与媒体内容代理（buildMediaContentUrl）保持一致。
 *
 * 外部绝对地址（http/https 开头）原样返回，不拼前缀、不附带 token，避免泄露登录态。
 *
 * @param url 后端返回的代理路径；可为空
 * @returns 可直接作为原生标签 src / href 的完整地址；入参为空时返回空串
 */
export function buildTerraMediaUrl(url: string | null | undefined): string {
  if (!url) return ''
  if (/^https?:\/\//i.test(url)) return url

  const path = url.startsWith(API_BASE) ? url : `${API_BASE}${url}`
  const token = getToken()
  if (!token) return path

  const separator = path.includes('?') ? '&' : '?'
  return `${path}${separator}${TOKEN_QUERY_PARAM}=${encodeURIComponent(token)}`
}
