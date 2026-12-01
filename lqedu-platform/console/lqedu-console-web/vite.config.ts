import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// 控制台与业务前端物理隔离；开发期把 /api 与 /actuator 代理到底座 console-api
export default defineConfig({
  plugins: [react()],
  server: {
    port: 8088,
    proxy: {
      '/api': { target: 'http://127.0.0.1:8099', changeOrigin: true },
      '/actuator': { target: 'http://127.0.0.1:8099', changeOrigin: true },
    },
  },
  build: { outDir: 'dist', sourcemap: false },
});
