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

// Vitest에는 federation 플러그인이 없어 remote 주소(courseMfe/…, enrollmentMfe/…)를 풀 수 없다.
// 모듈마다 가짜 id를 돌려줘 import 분석이 통과하게 한다. 실제 내용은 테스트의 vi.mock이 채운다.
const remoteStubs = {
  name: 'eduhub-remote-test-stubs',
  resolveId(id: string) {
    return /^(courseMfe|enrollmentMfe)\//.test(id) ? `\0remote-stub:${id}` : null;
  },
  load(id: string) {
    return id.startsWith('\0remote-stub:') ? 'export default undefined;' : null;
  },
};

export default defineConfig(({ mode }) => ({
  plugins: [
    react(),
    ...(mode === 'test' ? [remoteStubs] : []),
    // Vitest에서는 federation 플러그인 없이 돈다 (remote 모듈은 테스트에서 vi.mock으로 대체)
    ...(mode !== 'test'
      ? [
          federation({
            name: 'shell',
            remotes: {
              courseMfe: { type: 'module', name: 'courseMfe', entry: 'http://localhost:3001/remoteEntry.js' },
              enrollmentMfe: { type: 'module', name: 'enrollmentMfe', entry: 'http://localhost:3002/remoteEntry.js' },
            },
            shared,
            dts: false,
          }),
        ]
      : []),
  ],
  build: { target: 'chrome89' },
  server: {
    port: 3000,
    strictPort: true,
    // 백엔드에 CORS 설정이 없으므로 개발 서버가 /api 요청을 백엔드로 넘긴다
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  preview: {
    port: 3000,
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
