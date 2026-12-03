import { federation } from '@module-federation/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

// 세 앱(shell, course-mfe, enrollment-mfe)의 shared는 같은 내용이어야 한다 (React·라우터·MUI·api-client 한 벌)
const shared = {
  react: { singleton: true, requiredVersion: '^18.0.0' },
  'react-dom': { singleton: true, requiredVersion: '^18.0.0' },
  'react-router-dom': { singleton: true },
  '@mui/material': { singleton: true },
  '@emotion/react': { singleton: true },
  '@eduhub/api-client': { singleton: true },
};

export default defineConfig(({ mode }) => ({
  plugins: [
    react(),
    // Vitest에서는 federation 플러그인 없이 돈다
    ...(mode !== 'test'
      ? [
          federation({
            name: 'enrollmentMfe',
            filename: 'remoteEntry.js',
            exposes: {
              './EnrollButton': './src/components/EnrollButton.tsx',
              './MyEnrollmentsPage': './src/pages/MyEnrollmentsPage.tsx',
              './RosterPage': './src/pages/RosterPage.tsx',
            },
            shared,
            dts: false,
          }),
        ]
      : []),
  ],
  build: { target: 'chrome89' },
  server: {
    port: 3002,
    strictPort: true,
    // 백엔드에 CORS 설정이 없으므로 개발 서버가 /api 요청을 백엔드로 넘긴다
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  preview: {
    port: 3002,
    strictPort: true,
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
  },
}));
