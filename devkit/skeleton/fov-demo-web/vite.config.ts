// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'
import cesium from 'vite-plugin-cesium'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig(({ command }) => ({
  // 生产产物用相对路径，部署到 skeleton UI 的 /fov-demo/ 子路径；
  // 开发态用 /fov-demo/，便于通过 skeleton web 的 /fov-demo 代理同源访问。
  base: command === 'build' ? './' : '/fov-demo/',
  plugins: [vue(), cesium()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    host: '127.0.0.1',
    port: 5174,
    proxy: {
      '/pf-devkit': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true,
        ws: true,
      },
      '/oryx': {
        target: 'http://127.0.0.1:12022',
        changeOrigin: true,
        ws: true,
        rewrite: (path) => path.replace(/^\/oryx/, ''),
      },
    },
  },
  test: {
    environment: 'jsdom',
  },
}))
