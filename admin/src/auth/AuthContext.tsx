import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { api, type SessionUser } from '../api/client';

interface AuthState {
  user: SessionUser | null;
  /** false cho tới khi bootstrap (refresh + session) xong. */
  ready: boolean;
}

const AuthContext = createContext<AuthState>({ user: null, ready: true });

/**
 * Khởi động: hỏi máy chủ phiên cookie còn hiệu lực không (refresh lấy lại csrfToken, rồi session);
 * sau đó theo dõi ApiClient: refresh thất bại hoặc bị khóa → user = null → về màn đăng nhập.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ user: api.user, ready: false });
  useEffect(() => {
    let alive = true;
    const off = api.onSessionChange((user) => setState((s) => ({ ...s, user })));
    void api.bootstrap().then((user) => {
      if (alive) setState({ user, ready: true });
    });
    return () => {
      alive = false;
      off();
    };
  }, []);
  return <AuthContext.Provider value={state}>{children}</AuthContext.Provider>;
}

export function useCurrentUser(): SessionUser | null {
  return useContext(AuthContext).user;
}

/** Chỉ để điều hướng; quyền thật do backend kiểm tra ở mọi request /admin/**. */
export function RequireAdmin({ children }: { children: ReactNode }) {
  const { user, ready } = useContext(AuthContext);
  const location = useLocation();
  if (!ready) return <div className="empty-cell">Đang kiểm tra phiên đăng nhập…</div>;
  if (!user || user.role !== 'ADMIN') {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }
  return <>{children}</>;
}
