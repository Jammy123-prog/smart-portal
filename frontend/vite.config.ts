import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

// 后端地址：默认 8080，可用环境变量 PORTAL_API_TARGET 指向其他实例（如临时验证用的 18080）
const API_TARGET =
  (globalThis as { process?: { env?: Record<string, string | undefined> } }).process?.env?.PORTAL_API_TARGET ||
  'http://localhost:8080'

const proxy = {
  '/api': { target: API_TARGET, changeOrigin: true },
  '/uploads': { target: API_TARGET, changeOrigin: true },
}

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  server: {
    // 5173 已被本机其他应用占用，门户固定使用 5180
    port: 5180,
    strictPort: true,
    proxy,
  },
  preview: {
    port: 4173,
    proxy,
  },
  build: {
    chunkSizeWarningLimit: 900,
    rollupOptions: {
      output: {
        manualChunks: {
          vue: ['vue', 'vue-router', 'pinia'],
          'element-plus': ['element-plus', '@element-plus/icons-vue'],
          echarts: ['echarts'],
          markdown: ['marked', 'dompurify', 'highlight.js'],
        },
      },
    },
  },
})
