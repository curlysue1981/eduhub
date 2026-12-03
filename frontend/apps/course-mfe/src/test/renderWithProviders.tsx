import { render } from '@testing-library/react';
import type { ReactElement } from 'react';
import { MemoryRouter } from 'react-router-dom';

type Route = string | { pathname: string; state?: unknown };

/** MemoryRouter로 감싸 렌더링한다. remote는 AuthProvider를 만들지 않는다(D-70). */
export function renderWithProviders(ui: ReactElement, options: { route?: Route } = {}) {
  return render(<MemoryRouter initialEntries={[options.route ?? '/']}>{ui}</MemoryRouter>);
}
