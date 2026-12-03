import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach } from 'vitest';

// Vitest globals를 쓰지 않으므로 Testing Library의 자동 정리가 등록되지 않는다. 테스트마다 렌더링 결과를 지운다.
afterEach(() => {
  cleanup();
});
