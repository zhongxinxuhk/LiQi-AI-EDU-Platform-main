import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';
import { fileURLToPath } from 'node:url';

// 环境变量单一来源：仓库根 .env（与后端共用）
const envDir = fileURLToPath(new URL('../../../', import.meta.url));

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, envDir, '');
  const target = env.LQEDU_CONSOLE_API_TARGET || 'http://127.0.0.1:8099';
  return {
    envDir,
    plugins: [react()],
    server: {
      host: env.LQEDU_CONSOLE_WEB_HOST || '127.0.0.1',
      port: Number(env.LQEDU_CONSOLE_WEB_PORT || 8088),
      proxy: {
        '/api': { target, changeOrigin: true },
        '/actuator': { target, changeOrigin: true },
      },
    },
    build: { outDir: 'dist', sourcemap: false },
  };
});
