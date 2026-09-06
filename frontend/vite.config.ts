import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import UnoCSS from 'unocss/vite'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { NaiveUiResolver } from 'unplugin-vue-components/resolvers'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  plugins: [
    vue(),
    UnoCSS(),
    AutoImport({
      imports: ['vue', 'vue-router', 'pinia'],
      dts: 'src/types/auto-imports.d.ts',
    }),
    Components({
      resolvers: [NaiveUiResolver()],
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
        // 大依赖独立分包：echarts 仅图表页加载，naive-ui 版本内迭代不使业务 chunk 全量失效
        manualChunks: {
          echarts: ['echarts'],
          'naive-ui': ['naive-ui'],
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
