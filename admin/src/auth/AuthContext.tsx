import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { api, describeError, type SessionUser } from '../api/client';

interface AuthState {
  user: SessionUser | null;
  /** false cho tới khi bootstrap (refresh + session) xong. */
  ready: boolean;
  /** Phiên bị máy chủ từ chối giữa chừng (hết hạn / bị thu hồi), khác với người dùng tự đăng xuất. */
  expired: boolean;
  /** Khởi động không liên lạc được máy chủ (mất mạng, 5xx): chưa biết phiên còn hay hết. */
  bootError: string | null;
  retryBootstrap: () => void;
}

const AuthContext = createContext<AuthState>({
  user: null,
  ready: true,
  expired: false,
  bootError: null,
  retryBootstrap: () => {},
});

/**
 * Khởi động: hỏi máy chủ phiên cookie còn hiệu lực không (refresh lấy lại csrfToken, rồi session);
 * sau đó theo dõi ApiClient: refresh thất bại hoặc bị khóa → user = null → về màn đăng nhập.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<SessionUser | null>(api.user);
  const [ready, setReady] = useState(false);
  const [expired, setExpired] = useState(false);
  const [bootError, setBootError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let alive = true;
    const off = api.onSessionChange((next, reason) => {
      setUser(next);
      setExpired(next === null && reason === 'expired');
      if (next) setBootError(null);
    });
    setReady(false);
    setBootError(null);
    api.bootstrap().then(
      (u) => {
        if (!alive) return;
        setUser(u);
        setReady(true);
      },
      (e) => {
        if (!alive) return;
        setUser(null);
        setBootError(describeError(e));
        setReady(true);
      },
    );
    return () => {
      alive = false;
      off();
    };
  }, [attempt]);

  const retryBootstrap = useCallback(() => setAttempt((n) => n + 1), []);

  return (
    <AuthContext.Provider value={{ user, ready, expired, bootError, retryBootstrap }}>{children}</AuthContext.Provider>
  );
}

export function useCurrentUser(): SessionUser | null {
  return useContext(AuthContext).user;
}

export function useAuthStatus(): Pick<AuthState, 'expired' | 'bootError' | 'retryBootstrap'> {
  const { expired, bootError, retryBootstrap } = useContext(AuthContext);
  return { expired, bootError, retryBootstrap };
}

/** Chỉ để điều hướng; quyền thật do backend kiểm tra ở mọi request /admin/**. */
export function RequireAdmin({ children }: { children: ReactNode }) {
  const { user, ready, expired } = useContext(AuthContext);
  const location = useLocation();
  if (!ready) return <div className="empty-cell">Đang kiểm tra phiên đăng nhập…</div>;
  if (!user || user.role !== 'ADMIN') {
    return (
      <Navigate
        to="/login"
        replace
        state={{ from: location.pathname + location.search, sessionExpired: expired }}
      />
    );
  }
  return <>{children}</>;
}
