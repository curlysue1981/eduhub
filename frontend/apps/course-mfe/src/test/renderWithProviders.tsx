import { render } from '@testing-library/react';
import type { ReactElement } from 'react';
import { MemoryRouter } from 'react-router-dom';
import { AuthProvider } from '../auth/AuthContext';

type Route = string | { pathname: string; state?: unknown };

/** MemoryRouter + AuthProvider로 감싸 렌더링한다. 저장된 로그인 상태는 tokenStore로 미리 넣는다. */
export function renderWithProviders(ui: ReactElement, options: { route?: Route } = {}) {
  return render(
    <MemoryRouter initialEntries={[options.route ?? '/']}>
      <AuthProvider>{ui}</AuthProvider>
    </MemoryRouter>,
  );
}
