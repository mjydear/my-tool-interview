import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    host: '0.0.0.0',
    // 本地开发：把 /api 代理到 Spring Boot 后端（http://localhost:8080）。
    // 生产环境由 frontend/nginx.conf 的 location /api/ 反代，这里只在 dev 生效。
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
