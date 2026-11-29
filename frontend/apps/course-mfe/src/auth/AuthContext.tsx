import { type ReactNode, createContext, startTransition, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { authApi } from '../api/clients';
import { type AuthUser, TOKEN_KEY, UNAUTHORIZED_EVENT, USER_KEY, tokenStore } from '../api/http';

export interface AuthContextValue {
  user: AuthUser | null;
  isAdmin: boolean;
  /** 로그인 만료(401)로 로그아웃된 상태. 다시 로그인하면 해제된다. */
  expired: boolean;
  login: (employeeNo: string, password: string) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

/** 저장소에서 사용자를 복원한다. 토큰과 사용자 정보가 짝이 맞지 않으면 모두 지운다. */
function restoreUser(): AuthUser | null {
  const token = tokenStore.get();
  const user = tokenStore.user();
  if (token && user) return user;
  if (token || user) tokenStore.clear();
  return null;
}

/** 라우터 안에서 써야 한다(useNavigate). */
export function AuthProvider({ children }: { children: ReactNode }) {
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const [user, setUser] = useState<AuthUser | null>(restoreUser);
  const [expired, setExpired] = useState(false);

  // 이벤트 구독자가 최신 로그인 여부를 보도록 ref로 들고 있다.
  const userRef = useRef(user);
  userRef.current = user;

  // 로그인 화면이 아닌 곳으로 이동하면 만료 안내를 해제한다. (/login으로 가는 이동에서는 유지한다)
  useEffect(() => {
    if (pathname !== '/login') setExpired(false);
  }, [pathname]);

  // 401: 로그인 상태였을 때만 만료 처리한다. 이동은 보호 라우트(RequireAuth)가 user=null을 보고 한다.
  // 공개 화면에서는 이동하지 않는다 (D-52).
  useEffect(() => {
    const onUnauthorized = () => {
      if (!userRef.current) return;
      userRef.current = null;
      setUser(null);
      setExpired(true);
    };
    window.addEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
  }, []);

  // 다른 탭의 로그인·로그아웃을 따라간다. 토큰이 없어지면 비로그인(만료 안내는 켜지 않는다).
  useEffect(() => {
    const onStorage = (e: StorageEvent) => {
      if (e.key !== null && e.key !== TOKEN_KEY && e.key !== USER_KEY) return;
      // 읽기 전용 판정: 다른 탭이 토큰과 사용자를 차례로 쓰는 중간 상태를 지우지 않는다.
      const token = tokenStore.get();
      const stored = tokenStore.user();
      const next = token && stored ? stored : null;
      userRef.current = next;
      if (next) setExpired(false);
      setUser((prev) =>
        prev && next && prev.employeeId === next.employeeId && prev.role === next.role && prev.name === next.name
          ? prev
          : next,
      );
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, []);

  // 시작 시 토큰이 있으면 서버의 사용자 정보로 맞춘다. 401은 인터셉터가 처리한다.
  useEffect(() => {
    const token = tokenStore.get();
    if (!token) return;
    let cancelled = false;
    authApi
      .me()
      .then((res) => {
        const me = res.data;
        if (cancelled || !me || tokenStore.get() !== token) return;
        tokenStore.set(token, me);
        setUser(me);
      })
      .catch(() => {
        // 401은 인터셉터가 처리하고, 그 밖의 오류는 저장된 정보를 그대로 쓴다
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const login = useCallback(async (employeeNo: string, password: string) => {
    const res = await authApi.login({ loginRequest: { employeeNo, password } });
    const { accessToken, user: loggedIn } = res.data;
    if (!accessToken || !loggedIn) throw new Error('로그인 응답이 올바르지 않습니다.');
    tokenStore.set(accessToken, loggedIn);
    userRef.current = loggedIn;
    setUser(loggedIn);
    setExpired(false);
  }, []);

  const logout = useCallback(() => {
    tokenStore.clear();
    userRef.current = null;
    // 이동과 상태 변경을 한 번에 반영한다. 따로 반영되면 RequireAuth가 먼저 /login으로 보낼 수 있다.
    startTransition(() => {
      navigate('/');
      setUser(null);
      setExpired(false);
    });
  }, [navigate]);

  const value = useMemo<AuthContextValue>(
    () => ({ user, isAdmin: user?.role === 'ADMIN', expired, login, logout }),
    [user, expired, login, logout],
  );
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth는 AuthProvider 안에서만 쓸 수 있습니다.');
  return ctx;
}
