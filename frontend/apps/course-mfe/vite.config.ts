import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 3001,
    strictPort: true,
    // 백엔드에 CORS 설정이 없으므로 개발 서버가 /api 요청을 백엔드로 넘긴다
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  preview: {
    port: 3001,
    strictPort: true,
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
  },
});
