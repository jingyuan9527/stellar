import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  plugins: [
    vue(),
    AutoImport({
      imports: ['vue', 'vue-router', 'pinia'],
      dts: 'src/types/auto-imports.d.ts',
    }),
    Components({
      dts: 'src/types/components.d.ts',
    }),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  build: {
    rollupOptions: {
      output: {
        // 图表库只在有图表的路由按需加载。
        manualChunks: {
          echarts: ['echarts'],
        },
      },
    },
  },
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/api/, ''),
      },
      '/file': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
      // Memos 服务器回调本站的 webhook（生产由 nginx 转发，dev 由代理补齐，
      // 使设置抽屉里复制的 ${origin}/memos/webhook 在本地同样可用）
      '/memos/webhook': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
