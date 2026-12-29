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

/** FH2 SDK 鉴权配置：声明需透传的头名清单，并提供取值函数 */
export interface SdkAuth {
  /** 需透传的鉴权头名清单（SDK 据此生成 auth_keys 声明） */
  authKeys: string[]
  /** 请求时按需取值，闭包保证每次读取最新 token */
  headers: () => Record<string, string>
}

/**
 * 构建 FH2 SDK 鉴权对象。
 *
 * <p>FH2 私有化网关的 isv-webhook-auth 按 {@code auth_keys} 声明头读取凭据：
 * 只带 {@code X-User-Token} 会被判为未授权（现场 401 {@code rejected by webhook}），
 * 必须同时声明并发送额外的 {@code user_id} 头。因此「authKeys 并入附加头名」
 * 与「headers 发送附加头值」必须成对出现，缺一即失败。
 *
 * <p>所有接入 FH2 SDK 的组件（直播播放器 / 驾驶舱 / 航线编辑器）都须走本方法，
 * 避免各自硬编码导致鉴权头不一致。
 *
 * @param sdkAuthKey   附加鉴权头名（如 {@code user_id}），为空则不附加
 * @param sdkAuthValue 附加鉴权头值（如 {@code paas_test}）
 * @return SDK 鉴权配置
 */
export function buildSdkAuth(sdkAuthKey: string, sdkAuthValue: string): SdkAuth {
  return {
    authKeys: ['X-User-Token', ...(sdkAuthKey ? [sdkAuthKey] : [])],
    headers: () => ({
      'X-User-Token': localStorage.getItem('x-user-token') ?? '',
      ...(sdkAuthKey ? { [sdkAuthKey]: sdkAuthValue } : {}),
    }),
  }
}
