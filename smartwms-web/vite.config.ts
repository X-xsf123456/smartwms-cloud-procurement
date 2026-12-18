import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
export default defineConfig({
  plugins: [vue(), Components({ dts: false, resolvers: [ElementPlusResolver({ importStyle: false })] })],
  build: {
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (id.includes('/zrender/')) return 'zrender'
          if (
            id.includes('/element-plus/es/components/') &&
            /\/(table|date-picker|time-picker|calendar)\//.test(id)
          )
            return 'tables'
        },
      },
    },
  },
  server: { host: '127.0.0.1', port: 5188, strictPort: true, proxy: { '/api': 'http://127.0.0.1:8180' } },
})
