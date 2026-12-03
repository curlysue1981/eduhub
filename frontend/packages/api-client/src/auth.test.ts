import type { AxiosAdapter, InternalAxiosRequestConfig } from 'axios';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { http, tokenStore, TOKEN_KEY, UNAUTHORIZED_EVENT } from './auth';

const originalAdapter = http.defaults.adapter;

function useAdapter(status: number, seen?: (c: InternalAxiosRequestConfig) => void) {
  const adapter: AxiosAdapter = (config) => {
    seen?.(config);
    const response = { data: {}, status, statusText: '', headers: {}, config };
    return status >= 400
      ? Promise.reject(Object.assign(new Error(`HTTP ${status}`), { response, config, isAxiosError: true }))
      : Promise.resolve(response);
  };
  http.defaults.adapter = adapter;
}

describe('http', () => {
  const listener = vi.fn();

  beforeEach(() => {
    localStorage.clear();
    listener.mockClear();
    window.addEventListener(UNAUTHORIZED_EVENT, listener);
  });

  afterEach(() => {
    window.removeEventListener(UNAUTHORIZED_EVENT, listener);
    http.defaults.adapter = originalAdapter;
    vi.restoreAllMocks();
  });

  it('토큰이 있으면 Authorization 헤더를 붙인다', async () => {
    tokenStore.set('abc', { employeeNo: 'E1' });
    let auth: unknown;
    useAdapter(200, (c) => (auth = c.headers.get('Authorization')));
    await http.get('/api/v1/courses');
    expect(auth).toBe('Bearer abc');
  });

  it('토큰이 없으면 헤더를 붙이지 않는다', async () => {
    let auth: unknown = 'unset';
    useAdapter(200, (c) => (auth = c.headers.get('Authorization')));
    await http.get('/api/v1/courses');
    expect(auth).toBeUndefined();
  });

  it('401이면 토큰을 지우고 이벤트를 한 번 보낸다', async () => {
    tokenStore.set('abc', { employeeNo: 'E1' });
    useAdapter(401);
    await expect(http.get('/api/v1/me')).rejects.toBeTruthy();
    expect(tokenStore.get()).toBeNull();
    expect(tokenStore.user()).toBeNull();
    expect(listener).toHaveBeenCalledTimes(1);
  });

  it('요청 중 토큰이 바뀌면 401이어도 새 토큰을 유지하고 이벤트를 보내지 않는다', async () => {
    tokenStore.set('old', { employeeNo: 'E1' });
    useAdapter(401, () => tokenStore.set('new', { employeeNo: 'E2' }));
    await expect(http.get('/api/v1/me')).rejects.toBeTruthy();
    expect(tokenStore.get()).toBe('new');
    expect(listener).not.toHaveBeenCalled();
  });

  it('토큰 없이 나간 요청의 401은 이벤트를 보내지 않는다', async () => {
    useAdapter(401);
    await expect(http.get('/api/v1/courses')).rejects.toBeTruthy();
    expect(listener).not.toHaveBeenCalled();
  });

  it('403이면 토큰을 유지하고 이벤트를 보내지 않는다', async () => {
    tokenStore.set('abc', { employeeNo: 'E1' });
    useAdapter(403);
    await expect(http.get('/api/v1/admin/courses')).rejects.toBeTruthy();
    expect(localStorage.getItem(TOKEN_KEY)).toBe('abc');
    expect(listener).not.toHaveBeenCalled();
  });

  it('로그인 요청의 401은 토큰과 이벤트에 영향을 주지 않는다', async () => {
    tokenStore.set('abc', { employeeNo: 'E1' });
    useAdapter(401);
    await expect(http.post('/api/v1/auth/login', {})).rejects.toBeTruthy();
    expect(tokenStore.get()).toBe('abc');
    expect(listener).not.toHaveBeenCalled();
  });

  it('localStorage가 예외를 던져도 get은 null이다', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('denied');
    });
    expect(tokenStore.get()).toBeNull();
    expect(tokenStore.user()).toBeNull();
  });
});
