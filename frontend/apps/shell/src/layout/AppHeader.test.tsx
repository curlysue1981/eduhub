import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { authApi, tokenStore } from '@eduhub/api-client';
import { renderWithProviders } from '../test/renderWithProviders';
import AppHeader from './AppHeader';

vi.mock('@eduhub/api-client', async (orig) => ({ ...(await orig<typeof import('@eduhub/api-client')>()), authApi: { login: vi.fn(), me: vi.fn() } }));

function loginAs(role: string, name: string) {
  const me = { employeeId: 1, employeeNo: 'X', name, role };
  tokenStore.set('t', me);
  vi.mocked(authApi.me).mockResolvedValue({ data: me } as never);
}

describe('AppHeader', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.mocked(authApi.me).mockReset();
  });

  it('비로그인이면 교육과정과 로그인만 보인다', () => {
    renderWithProviders(<AppHeader />);
    expect(screen.getByRole('link', { name: '교육과정' })).toHaveAttribute('href', '/');
    expect(screen.getByRole('link', { name: '로그인' })).toHaveAttribute('href', '/login');
    expect(screen.queryByText('내 신청 내역')).not.toBeInTheDocument();
    expect(screen.queryByText('관리')).not.toBeInTheDocument();
    expect(screen.queryByText('로그아웃')).not.toBeInTheDocument();
  });

  it('사원이면 내 신청 내역과 이름·로그아웃이 보이고 관리는 없다', () => {
    loginAs('EMPLOYEE', '홍길동');
    renderWithProviders(<AppHeader />);
    expect(screen.getByRole('link', { name: '내 신청 내역' })).toHaveAttribute('href', '/my/enrollments');
    expect(screen.getByText('홍길동')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '로그아웃' })).toBeInTheDocument();
    expect(screen.queryByText('관리')).not.toBeInTheDocument();
  });

  it('관리자면 관리 메뉴가 보이고 로그아웃하면 로그인 링크로 바뀐다', async () => {
    loginAs('ADMIN', '관리자');
    renderWithProviders(<AppHeader />);
    expect(screen.getByRole('link', { name: '관리' })).toHaveAttribute('href', '/admin/courses');

    await userEvent.click(screen.getByRole('button', { name: '로그아웃' }));

    await waitFor(() => expect(screen.getByRole('link', { name: '로그인' })).toBeInTheDocument());
    expect(screen.queryByText('관리')).not.toBeInTheDocument();
  });
});
