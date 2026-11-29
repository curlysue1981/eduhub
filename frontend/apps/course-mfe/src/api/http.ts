import type { UserResponse } from '@eduhub/api-client';
import { Configuration } from '@eduhub/api-client';
import axios from 'axios';

export const TOKEN_KEY = 'eduhub.accessToken';
export const USER_KEY = 'eduhub.user';
/** 인증이 필요한 요청이 401을 받았을 때 window로 보내는 이벤트 */
export const UNAUTHORIZED_EVENT = 'eduhub:unauthorized';

const LOGIN_PATH = '/api/v1/auth/login';

/** 로그인한 사용자 정보. /api/v1/me 응답 타입을 그대로 쓴다. */
export type AuthUser = UserResponse;

/** 저장된 JSON이 사용자 모양(employeeId, employeeNo, name, role)이 아니면 null */
function parseUser(value: unknown): AuthUser | null {
  const v = value as Record<string, unknown> | null;
  if (
    v &&
    typeof v === 'object' &&
    typeof v.employeeId === 'number' &&
    typeof v.employeeNo === 'string' &&
    typeof v.name === 'string' &&
    typeof v.role === 'string'
  ) {
    return v as AuthUser;
  }
  return null;
}

/** 토큰·사용자 저장소 (D-63: localStorage). 접근할 수 없는 환경이면 null·무시로 동작한다. */
export const tokenStore = {
  get(): string | null {
    try {
      return localStorage.getItem(TOKEN_KEY);
    } catch {
      return null;
    }
  },
  user(): AuthUser | null {
    try {
      const raw = localStorage.getItem(USER_KEY);
      return raw ? parseUser(JSON.parse(raw)) : null;
    } catch {
      return null;
    }
  },
  set(token: string, user: AuthUser): void {
    try {
      localStorage.setItem(TOKEN_KEY, token);
      localStorage.setItem(USER_KEY, JSON.stringify(user));
    } catch {
      // 저장할 수 없으면 무시한다
    }
  },
  clear(): void {
    try {
      localStorage.removeItem(TOKEN_KEY);
      localStorage.removeItem(USER_KEY);
    } catch {
      // 무시
    }
  },
};

/** 모든 API 인스턴스가 공유하는 설정. 같은 출처(/api/...)로 요청하고 프록시가 백엔드로 넘긴다. */
export const configuration = new Configuration({ basePath: '' });

export const http = axios.create();

http.interceptors.request.use((config) => {
  const token = tokenStore.get();
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`);
  }
  return config;
});

/** 요청이 실제로 보낸 Bearer 토큰. 없으면 null. AxiosHeaders와 일반 객체 모두 읽는다. */
function sentToken(headers: unknown): string | null {
  const h = headers as { get?: (name: string) => unknown; Authorization?: unknown; authorization?: unknown } | undefined;
  const value = typeof h?.get === 'function' ? h.get('Authorization') : (h?.Authorization ?? h?.authorization);
  return typeof value === 'string' && value.startsWith('Bearer ') ? value.slice('Bearer '.length) : null;
}

http.interceptors.response.use(
  (response) => response,
  (error: unknown) => {
    const e = error as {
      response?: { status?: number };
      config?: { url?: string; headers?: unknown };
    } | null;
    if (e?.response?.status === 401 && !e.config?.url?.includes(LOGIN_PATH)) {
      // 요청이 보낸 토큰이 지금 토큰과 같을 때만 만료로 본다. 토큰 없이 나갔거나 그 사이 바뀌었으면(재로그인 등) 무시한다.
      const sent = sentToken(e.config?.headers);
      if (sent && sent === tokenStore.get()) {
        tokenStore.clear();
        window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
      }
    }
    return Promise.reject(error);
  },
);
