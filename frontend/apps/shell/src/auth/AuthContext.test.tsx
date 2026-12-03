import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { authApi, UNAUTHORIZED_EVENT, tokenStore } from '@eduhub/api-client';
import { AuthProvider, useAuth } from './AuthContext';
import RequireAuth from './RequireAuth';

vi.mock('@eduhub/api-client', async (orig) => ({ ...(await orig<typeof import('@eduhub/api-client')>()), authApi: { login: vi.fn(), me: vi.fn() } }));

const mockedLogin = vi.mocked(authApi.login);
const mockedMe = vi.mocked(authApi.me);
const admin = { employeeId: 1, employeeNo: 'A0001', name: '관리자', role: 'ADMIN' };

function Probe() {
  const { user, isAdmin, expired, login, logout } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  return (
    <div>
      <div data-testid="user">{user ? user.name : 'none'}</div>
      <div data-testid="admin">{String(isAdmin)}</div>
      <div data-testid="expired">{String(expired)}</div>
      <div data-testid="path">{location.pathname}</div>
      <div data-testid="from">{(location.state as { from?: string } | null)?.from ?? ''}</div>
      <button onClick={() => login('A0001', 'pw').catch(() => undefined)}>로그인</button>
      <button onClick={logout}>로그아웃</button>
      <button onClick={() => navigate('/login')}>이동:/login</button>
      <button onClick={() => navigate('/')}>이동:/</button>
    </div>
  );
}

function setup(path = '/') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <Routes>
          <Route
            path="/admin/*"
            element={
              <RequireAuth admin>
                <Probe />
              </RequireAuth>
            }
          />
          <Route path="*" element={<Probe />} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('AuthProvider', () => {
  beforeEach(() => {
    localStorage.clear();
    mockedLogin.mockReset();
    mockedMe.mockReset();
    mockedMe.mockResolvedValue({ data: admin } as never);
  });

  it('로그인에 성공하면 사용자와 토큰을 저장한다', async () => {
    mockedLogin.mockResolvedValue({ data: { accessToken: 't1', user: admin } } as never);
    setup();

    await userEvent.click(screen.getByText('로그인'));

    await waitFor(() => expect(screen.getByTestId('user')).toHaveTextContent('관리자'));
    expect(screen.getByTestId('admin')).toHaveTextContent('true');
    expect(tokenStore.get()).toBe('t1');
    expect(tokenStore.user()).toEqual(admin);
    expect(mockedLogin).toHaveBeenCalledWith({ loginRequest: { employeeNo: 'A0001', password: 'pw' } });
  });

  it('로그아웃하면 저장소를 비우고 /로 이동한다', async () => {
    tokenStore.set('t1', admin);
    setup('/admin/courses');
    expect(screen.getByTestId('user')).toHaveTextContent('관리자');

    await userEvent.click(screen.getByText('로그아웃'));

    expect(screen.getByTestId('user')).toHaveTextContent('none');
    expect(screen.getByTestId('path')).toHaveTextContent('/');
    expect(tokenStore.get()).toBeNull();
  });

  it('보호 라우트에서 401 이벤트를 받으면 /login으로 보내고 만료 상태로 둔다', async () => {
    tokenStore.set('t1', admin);
    setup('/admin/courses?page=2');
    await waitFor(() => expect(mockedMe).toHaveBeenCalled());

    act(() => {
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
    });

    expect(screen.getByTestId('user')).toHaveTextContent('none');
    expect(screen.getByTestId('expired')).toHaveTextContent('true');
    expect(screen.getByTestId('path')).toHaveTextContent('/login');
    expect(screen.getByTestId('from')).toHaveTextContent('/admin/courses?page=2');
  });

  it('보호 라우트에서 401 이벤트가 두 번 와도 처음 from이 유지된다', async () => {
    tokenStore.set('t1', admin);
    setup('/admin/courses');
    await waitFor(() => expect(mockedMe).toHaveBeenCalled());

    act(() => {
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
    });
    act(() => {
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
    });

    expect(screen.getByTestId('path')).toHaveTextContent('/login');
    expect(screen.getByTestId('from')).toHaveTextContent('/admin/courses');
  });

  it('공개 라우트에서 401 이벤트를 받으면 이동하지 않고 user만 비운다', async () => {
    tokenStore.set('t1', admin);
    setup('/courses/1');
    await waitFor(() => expect(mockedMe).toHaveBeenCalled());

    act(() => {
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
    });

    expect(screen.getByTestId('user')).toHaveTextContent('none');
    expect(screen.getByTestId('expired')).toHaveTextContent('true');
    expect(screen.getByTestId('path')).toHaveTextContent('/courses/1');
  });

  it('비로그인 상태의 401 이벤트는 무시한다', () => {
    setup('/courses/1');

    act(() => {
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
    });

    expect(screen.getByTestId('expired')).toHaveTextContent('false');
    expect(screen.getByTestId('path')).toHaveTextContent('/courses/1');
  });

  it('관리자 화면에서 로그아웃하면 /로 이동한다', async () => {
    tokenStore.set('t1', admin);
    setup('/admin/courses');

    await userEvent.click(screen.getByText('로그아웃'));

    expect(screen.getByTestId('path')).toHaveTextContent('/');
    expect(screen.getByTestId('user')).toHaveTextContent('none');
    expect(screen.getByTestId('from')).toHaveTextContent('');
  });

  it('만료 안내는 로그인 화면에서는 유지되고 다른 화면으로 가면 해제된다', async () => {
    tokenStore.set('t1', admin);
    setup('/courses/1');
    await waitFor(() => expect(mockedMe).toHaveBeenCalled());
    act(() => {
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
    });
    expect(screen.getByTestId('expired')).toHaveTextContent('true');

    await userEvent.click(screen.getByText('이동:/login'));
    expect(screen.getByTestId('expired')).toHaveTextContent('true');

    await userEvent.click(screen.getByText('이동:/'));
    expect(screen.getByTestId('expired')).toHaveTextContent('false');
  });

  it('다른 탭에서 로그아웃하면 비로그인이 되고 만료 안내는 켜지 않는다', async () => {
    tokenStore.set('t1', admin);
    setup('/courses/1');
    await waitFor(() => expect(mockedMe).toHaveBeenCalled());

    act(() => {
      tokenStore.clear();
      window.dispatchEvent(new StorageEvent('storage', { key: 'eduhub.accessToken', newValue: null }));
    });

    expect(screen.getByTestId('user')).toHaveTextContent('none');
    expect(screen.getByTestId('expired')).toHaveTextContent('false');
  });

  it('다른 탭에서 다른 사용자로 로그인하면 그 사용자로 바뀐다', async () => {
    tokenStore.set('t1', admin);
    setup('/courses/1');
    await waitFor(() => expect(mockedMe).toHaveBeenCalled());

    act(() => {
      tokenStore.set('t2', { employeeId: 2, employeeNo: 'E1002', name: '사원', role: 'EMPLOYEE' });
      window.dispatchEvent(new StorageEvent('storage', { key: 'eduhub.user' }));
    });

    expect(screen.getByTestId('user')).toHaveTextContent('사원');
    expect(screen.getByTestId('admin')).toHaveTextContent('false');
  });

  it('다른 탭이 토큰만 쓴 중간 상태에서는 저장소를 지우지 않고 사용자를 비운 뒤, 사용자까지 쓰이면 로그인한다', async () => {
    tokenStore.set('t1', admin);
    setup('/courses/1');
    await waitFor(() => expect(mockedMe).toHaveBeenCalled());

    act(() => {
      localStorage.removeItem('eduhub.user');
      localStorage.setItem('eduhub.accessToken', 't2');
      window.dispatchEvent(new StorageEvent('storage', { key: 'eduhub.accessToken', newValue: 't2' }));
    });
    expect(screen.getByTestId('user')).toHaveTextContent('none');
    expect(localStorage.getItem('eduhub.accessToken')).toBe('t2');

    act(() => {
      tokenStore.set('t2', { employeeId: 2, employeeNo: 'E1002', name: '사원', role: 'EMPLOYEE' });
      window.dispatchEvent(new StorageEvent('storage', { key: 'eduhub.user' }));
    });
    expect(screen.getByTestId('user')).toHaveTextContent('사원');
    expect(tokenStore.get()).toBe('t2');
  });

  it('무관한 키의 storage 이벤트는 무시한다', async () => {
    tokenStore.set('t1', admin);
    setup('/courses/1');
    await waitFor(() => expect(mockedMe).toHaveBeenCalled());

    act(() => {
      tokenStore.clear();
      window.dispatchEvent(new StorageEvent('storage', { key: 'other' }));
    });

    expect(screen.getByTestId('user')).toHaveTextContent('관리자');
  });

  it('시작할 때 저장된 사용자를 복원하고 /me로 맞춘다', async () => {
    tokenStore.set('t1', { ...admin, name: '옛이름' });
    mockedMe.mockResolvedValue({ data: { ...admin, name: '새이름' } } as never);

    setup();

    expect(screen.getByTestId('user')).toHaveTextContent('옛이름');
    await waitFor(() => expect(screen.getByTestId('user')).toHaveTextContent('새이름'));
    expect(tokenStore.user()?.name).toBe('새이름');
  });

  it('저장된 사용자 모양이 틀리면 무시하고 토큰을 지운다', () => {
    localStorage.setItem('eduhub.accessToken', 't1');
    localStorage.setItem('eduhub.user', JSON.stringify({ name: 1 }));

    setup();

    expect(screen.getByTestId('user')).toHaveTextContent('none');
    expect(tokenStore.get()).toBeNull();
    expect(mockedMe).not.toHaveBeenCalled();
  });
});
