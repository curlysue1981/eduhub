import { screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from './App';
import { authApi } from './api/clients';
import { tokenStore } from './api/http';
import { renderWithProviders } from './test/renderWithProviders';

vi.mock('./api/clients', () => ({ authApi: { login: vi.fn(), me: vi.fn() } }));
vi.mock('./api/courseApi', () => ({ courseApi: {}, courseAdminApi: {} }));
vi.mock('./admin/AdminRoutes', () => ({ default: () => <div>관리 화면</div> }));
vi.mock('./pages/CourseListPage', () => ({ default: () => <div>목록 화면</div> }));
vi.mock('./pages/CourseDetailPage', () => ({ default: () => <div>상세 화면</div> }));

describe('App 라우팅', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.mocked(authApi.me).mockReset();
  });

  it('비로그인이 /admin/courses에 가면 로그인 화면으로 간다', () => {
    renderWithProviders(<App />, { route: '/admin/courses' });
    expect(screen.getByRole('heading', { name: '로그인' })).toBeInTheDocument();
    expect(screen.queryByText('관리 화면')).not.toBeInTheDocument();
  });

  it('비로그인이 /my/enrollments에 가면 로그인 화면으로 간다', () => {
    renderWithProviders(<App />, { route: '/my/enrollments' });
    expect(screen.getByRole('heading', { name: '로그인' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: '내 신청 내역' })).not.toBeInTheDocument();
  });

  it('사원이 /admin/courses에 가면 안내 문구를 본다', () => {
    const me = { employeeId: 2, employeeNo: 'E1002', name: '사원', role: 'EMPLOYEE' };
    tokenStore.set('t', me);
    vi.mocked(authApi.me).mockResolvedValue({ data: me } as never);
    renderWithProviders(<App />, { route: '/admin/courses' });
    expect(screen.getByText('관리자만 사용할 수 있는 화면입니다.')).toBeInTheDocument();
    expect(screen.queryByText('관리 화면')).not.toBeInTheDocument();
  });

  it('비로그인이 명단 화면에 가면 로그인 화면으로 간다', () => {
    renderWithProviders(<App />, { route: '/admin/sessions/10/roster' });
    expect(screen.getByRole('heading', { name: '로그인' })).toBeInTheDocument();
    expect(screen.queryByText('관리 화면')).not.toBeInTheDocument();
  });

  it('사원이 명단 화면에 가면 안내 문구를 본다', () => {
    const me = { employeeId: 2, employeeNo: 'E1002', name: '사원', role: 'EMPLOYEE' };
    tokenStore.set('t', me);
    vi.mocked(authApi.me).mockResolvedValue({ data: me } as never);
    renderWithProviders(<App />, { route: '/admin/sessions/10/roster' });
    expect(screen.getByText('관리자만 사용할 수 있는 화면입니다.')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: '회차 명단' })).not.toBeInTheDocument();
  });

  it('관리자는 관리 화면을 본다', () => {
    const me = { employeeId: 1, employeeNo: 'A0001', name: '관리자', role: 'ADMIN' };
    tokenStore.set('t', me);
    vi.mocked(authApi.me).mockResolvedValue({ data: me } as never);
    renderWithProviders(<App />, { route: '/admin/courses' });
    expect(screen.getByText('관리 화면')).toBeInTheDocument();
  });
});
