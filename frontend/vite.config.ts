import { fileURLToPath, URL } from 'node:url'

import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  // 开发期把 /api 转发到 Spring Boot；用 VITE_PROXY_TARGET 可以切换到测试库实例
  const target = env.VITE_PROXY_TARGET || 'http://localhost:8080'

  return {
    plugins: [vue()],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
      },
    },
    server: {
      // 默认监听 0.0.0.0，支持用本机局域网 IP + 端口访问（只允许本机时设 VITE_DEV_HOST=localhost）
      host: env.VITE_DEV_HOST || '0.0.0.0',
      port: Number(env.VITE_DEV_PORT || 5173),
      proxy: {
        '/api': {
          target,
          changeOrigin: true,
        },
      },
    },
  }
})