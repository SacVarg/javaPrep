import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { api, getToken, setToken, ApiError } from '../services/api';
import type { AuthResponse, User } from '../types/api';

interface AuthState {
  user: User | null;
  loading: boolean;
  login: (email: string, password: string) => Promise<User>;
  logout: () => void;
  refresh: () => Promise<void>;
  setUser: (user: User) => void;
}

const AuthContext = createContext<AuthState | null>(null);
const SESSION_RETRY_MS = 3000;

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [loading, setLoading] = useState(true);
  const refreshingRef = useRef(false);
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const refresh = useCallback(async () => {
    if (refreshingRef.current) return;
    const token = getToken();
    if (!token) {
      setUser(null);
      setLoading(false);
      return;
    }
    refreshingRef.current = true;
    try {
      const me = await api<User>('/api/auth/me');
      if (!mountedRef.current || getToken() !== token) return;
      setUser(me);
      setLoading(false);
    } catch (err) {
      if (!mountedRef.current || getToken() !== token) {
        if (!getToken()) setLoading(false);
        return;
      }
      if (err instanceof ApiError && err.status === 401) {
        // Invalid authentication is the only condition that clears the session.
        setUser(null);
        setLoading(false);
      }
      // Transient outages (502/503/504, network errors, Render wake) keep the token
      // and authenticated user; the retry effect below restores the session.
    } finally {
      refreshingRef.current = false;
    }
  }, []);

  useEffect(() => {
    refresh();
    const onUnauthorized = () => setUser(null);
    window.addEventListener('academy:unauthorized', onUnauthorized);
    return () => window.removeEventListener('academy:unauthorized', onUnauthorized);
  }, [refresh]);

  useEffect(() => {
    if (!loading || !getToken()) return;
    const retry = () => {
      if (document.visibilityState !== 'hidden') refresh();
    };
    const timer = window.setInterval(retry, SESSION_RETRY_MS);
    const onOnline = () => refresh();
    const onVisible = () => {
      if (document.visibilityState === 'visible') refresh();
    };
    window.addEventListener('online', onOnline);
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      window.clearInterval(timer);
      window.removeEventListener('online', onOnline);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [loading, refresh]);

  const login = useCallback(async (email: string, password: string) => {
    try {
      const res = await api<AuthResponse>('/api/auth/login', {
        method: 'POST',
        body: { email, password },
        // A sleeping Render instance can return 502 or reject the request for ~1-2 minutes.
        retries: 25,
        retryDelayMs: 3000,
      });
      setToken(res.token);
      setUser(res.user);
      setLoading(false);
      return res.user;
    } catch (err) {
      if (err instanceof ApiError) throw err;
      throw err;
    }
  }, []);

  const logout = useCallback(() => {
    setToken(null);
    setUser(null);
    setLoading(false);
  }, []);

  const value = useMemo(
    () => ({ user, loading, login, logout, refresh, setUser }),
    [user, loading, login, logout, refresh],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}
