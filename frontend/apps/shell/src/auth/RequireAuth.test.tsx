import { screen, waitFor } from '@testing-library/react';
import { Route, Routes, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { authApi, tokenStore } from '@eduhub/api-client';
import { renderWithProviders } from '../test/renderWithProviders';
import RequireAuth from './RequireAuth';

vi.mock('@eduhub/api-client', async (orig) => ({ ...(await orig<typeof import('@eduhub/api-client')>()), authApi: { login: vi.fn(), me: vi.fn() } }));

function LoginStub() {
  const location = useLocation();
  return <div>로그인 화면 from={(location.state as { from?: string } | null)?.from}</div>;
}

function renderAt(path: string) {
  return renderWithProviders(
    <Routes>
      <Route path="/login" element={<LoginStub />} />
      <Route
        path="/admin/*"
        element={
          <RequireAuth admin>
            <div>관리 화면</div>
          </RequireAuth>
        }
      />
    </Routes>,
    { route: path },
  );
}

describe('RequireAuth', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.mocked(authApi.me).mockReset();
  });

  it('비로그인이면 /login으로 보내고 from을 저장한다', () => {
    renderAt('/admin/courses?x=1');
    expect(screen.getByText('로그인 화면 from=/admin/courses?x=1')).toBeInTheDocument();
  });

  it('사원이 관리자 라우트에 오면 안내 문구를 보여 준다', () => {
    const me = { employeeId: 2, employeeNo: 'E1002', name: '사원', role: 'EMPLOYEE' };
    tokenStore.set('t', me);
    vi.mocked(authApi.me).mockResolvedValue({ data: me } as never);
    renderAt('/admin/courses');
    expect(screen.getByText('관리자만 사용할 수 있는 화면입니다.')).toBeInTheDocument();
    expect(screen.queryByText('관리 화면')).not.toBeInTheDocument();
  });

  it('관리자면 자식을 보여 준다', async () => {
    const me = { employeeId: 1, employeeNo: 'A0001', name: '관리자', role: 'ADMIN' };
    tokenStore.set('t', me);
    vi.mocked(authApi.me).mockResolvedValue({ data: me } as never);
    renderAt('/admin/courses');
    await waitFor(() => expect(screen.getByText('관리 화면')).toBeInTheDocument());
  });
});
