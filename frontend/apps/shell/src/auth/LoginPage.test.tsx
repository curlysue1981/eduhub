import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { authApi, UNAUTHORIZED_EVENT, tokenStore } from '@eduhub/api-client';
import { renderWithProviders } from '../test/renderWithProviders';
import LoginPage from './LoginPage';

vi.mock('@eduhub/api-client', async (orig) => ({ ...(await orig<typeof import('@eduhub/api-client')>()), authApi: { login: vi.fn(), me: vi.fn() } }));

const mockedLogin = vi.mocked(authApi.login);
const user = { employeeId: 1, employeeNo: 'A0001', name: '관리자', role: 'ADMIN' };

function renderLogin(route: string | { pathname: string; state?: unknown } = '/login') {
  return renderWithProviders(
    <Routes>
      <Route path="/" element={<div>홈 화면</div>} />
      <Route path="/admin/courses" element={<div>관리 화면</div>} />
      <Route path="/login" element={<LoginPage />} />
    </Routes>,
    { route },
  );
}

async function submit() {
  await userEvent.type(screen.getByLabelText(/사번/), 'A0001');
  await userEvent.type(screen.getByLabelText(/비밀번호/), 'pw');
  await userEvent.click(screen.getByRole('button', { name: '로그인' }));
}

describe('LoginPage', () => {
  beforeEach(() => {
    localStorage.clear();
    mockedLogin.mockReset();
  });

  it('성공하면 from으로 이동한다', async () => {
    mockedLogin.mockResolvedValue({ data: { accessToken: 't', user } } as never);
    renderLogin({ pathname: '/login', state: { from: '/admin/courses' } });
    await submit();
    await waitFor(() => expect(screen.getByText('관리 화면')).toBeInTheDocument());
  });

  it('from이 없으면 /로 이동한다', async () => {
    mockedLogin.mockResolvedValue({ data: { accessToken: 't', user } } as never);
    renderLogin();
    await submit();
    await waitFor(() => expect(screen.getByText('홈 화면')).toBeInTheDocument());
  });

  it.each(['https://evil.com/x', '//evil.com', '/\\evil.com', '/login?x=1'])(
    '안전하지 않은 from(%s)이면 /로 이동한다',
    async (from) => {
      mockedLogin.mockResolvedValue({ data: { accessToken: 't', user } } as never);
      renderLogin({ pathname: '/login', state: { from } });
      await submit();
      await waitFor(() => expect(screen.getByText('홈 화면')).toBeInTheDocument());
    },
  );

  it('401이면 사번·비밀번호 안내 문구를 보여 준다', async () => {
    mockedLogin.mockRejectedValue({ response: { status: 401, data: { detail: '인증 실패' } } });
    renderLogin();
    await submit();
    expect(await screen.findByText('사번 또는 비밀번호가 올바르지 않습니다.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '로그인' })).toBeEnabled();
  });

  it('그 밖의 오류는 서버 detail을 보여 준다', async () => {
    mockedLogin.mockRejectedValue({ response: { status: 500, data: { detail: '서버 오류입니다' } } });
    renderLogin();
    await submit();
    expect(await screen.findByText('서버 오류입니다')).toBeInTheDocument();
  });

  it('만료 상태면 만료 문구를 보여 준다', async () => {
    tokenStore.set('t', user);
    vi.mocked(authApi.me).mockResolvedValue({ data: user } as never);
    renderLogin();
    expect(screen.queryByText(/만료/)).not.toBeInTheDocument();
    act(() => {
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
    });
    expect(await screen.findByText('로그인이 만료되었습니다. 다시 로그인해 주세요.')).toBeInTheDocument();
  });
});
