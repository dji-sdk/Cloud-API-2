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

/**
 * 空 body JSON 响应兜底。
 *
 * <p><b>背景</b>：FH2 私有化 V1.1.0 的直播指标接口
 * `POST {baseUrl}:59090/v1/privatization/live/metrics` 由 `dronenet-monitor` 处理，
 * 数据已落库但返回 `HTTP 200` + <b>空 body</b>。驾驶舱前端直接 `await res.json()`，
 * 抛 `Unexpected end of JSON input`（HYAPP-219328 #6）。属响应契约缺陷，非数据丢失。
 *
 * <p><b>策略</b>：只对命中的指标接口做窄口径包装 —— 读到空 body 时替换为 `{}`，
 * 其余接口一律原样透传。不做全局 fetch 改写，避免影响其他请求的语义。
 *
 * <p><b>移除时机</b>：平台侧返回合法 JSON（`{}` 或 `{"code":0}`）后，
 * 删除本文件与 {@link installEmptyJsonBodyFallback} 的调用点即可。
 */

/** 需要兜底空 body 的接口路径片段（精确到指标上报接口，不做宽泛匹配）。 */
const EMPTY_BODY_FALLBACK_PATHS = ['/v1/privatization/live/metrics']

/** 空 body 时替换成的合法 JSON 内容。 */
const EMPTY_BODY_PLACEHOLDER = '{}'

/**
 * 不允许携带响应体的状态码（Fetch 规范：204 No Content / 205 Reset Content）。
 *
 * <p>用它们构造 `new Response(body, { status })` 会直接抛
 * `TypeError: Invalid response status code 204`，兜底反而把请求变成 reject。
 */
const NULL_BODY_STATUSES: readonly number[] = [204, 205]

/** 原始 fetch 引用，用于卸载时还原。 */
let _originalFetch: typeof window.fetch | null = null

/**
 * 判断 URL 是否命中需要兜底空 body 的接口。
 *
 * @param input fetch 的第一个参数，可能是 string / URL / Request
 * @return 命中返回 true
 */
function matchesFallbackPath(input: RequestInfo | URL): boolean {
  const url = typeof input === 'string'
    ? input
    : input instanceof URL
      ? input.href
      : input.url

  return EMPTY_BODY_FALLBACK_PATHS.some((path) => url.includes(path))
}

/**
 * 若响应为空 body 则替换为合法 JSON 响应。
 *
 * <p>用 `clone()` 读取内容，不消费原始响应体；非空时原样返回原始响应。
 *
 * <p>204/205 等 null-body 状态码不能带 body 重建响应，此时改为以 200 返回 `{}`，
 * 否则构造 `Response` 会抛 TypeError，兜底退化成请求失败。
 *
 * @param response 原始响应
 * @return 空 body 时返回内容为 `{}` 的新响应，否则返回原始响应
 */
async function withJsonPlaceholder(response: Response): Promise<Response> {
  // 只处理成功响应：非 2xx 的错误体由调用方自行处理，不在此改写
  if (!response.ok) {
    return response
  }

  const text = await response.clone().text()
  if (text.trim() !== '') {
    return response
  }

  // null-body 状态码必须降级为 200 才能携带 `{}`
  const status = NULL_BODY_STATUSES.includes(response.status) ? 200 : response.status

  return new Response(EMPTY_BODY_PLACEHOLDER, {
    status,
    statusText: response.statusText,
    headers: response.headers,
  })
}

/**
 * 安装空 body JSON 兜底。多次调用安全。
 *
 * <p>必须在驾驶舱发起指标上报之前安装，故置于 {@link installCockpitCompatStubs}
 * 同一调用时机（`loadCockpit` 之前）。
 */
export function installEmptyJsonBodyFallback(): void {
  if (_originalFetch) {
    return
  }

  // 保留原始引用（不 bind），卸载时才能精确还原，避免留下包装层
  const original = window.fetch
  _originalFetch = original

  window.fetch = async (input: RequestInfo | URL, init?: RequestInit): Promise<Response> => {
    const response = await original.call(window, input, init)
    if (!matchesFallbackPath(input)) {
      return response
    }
    return withJsonPlaceholder(response)
  }
}

/** 还原原始 fetch（供测试与卸载使用）。 */
export function uninstallEmptyJsonBodyFallback(): void {
  if (!_originalFetch) {
    return
  }
  window.fetch = _originalFetch
  _originalFetch = null
}