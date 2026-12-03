// 프론트엔드 전체(apps/*, packages/*) ESLint 설정. 실행: frontend/에서 npm run lint (CI, D-73)
import js from '@eslint/js';
import reactHooks from 'eslint-plugin-react-hooks';
import globals from 'globals';
import tseslint from 'typescript-eslint';

export default tseslint.config(
  {
    // 빌드 결과와 OpenAPI 생성 코드(D-69)는 검사하지 않는다
    ignores: ['**/dist/**', '**/node_modules/**', 'packages/api-client/src/generated/**'],
  },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  {
    files: ['**/*.{ts,tsx}'],
    languageOptions: {
      ecmaVersion: 2022,
      globals: { ...globals.browser, ...globals.node },
    },
    plugins: { 'react-hooks': reactHooks },
    rules: {
      'react-hooks/rules-of-hooks': 'error',
      'react-hooks/exhaustive-deps': 'warn',
    },
  },
);
