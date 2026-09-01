import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import { useNavigate } from 'react-router-dom';
import { useQueryClient } from '@tanstack/react-query';
import {
  apiClient,
  getAuthToken,
  setAuthToken,
  setUnauthorizedHandler,
  type AuthCredentials,
  type AuthResponse,
  type AuthUser,
} from '../../lib/api-client';

interface AuthContextValue {
  user: AuthUser | null;
  token: string | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  login: (credentials: AuthCredentials) => Promise<AuthResponse>;
  register: (credentials: AuthCredentials) => Promise<AuthResponse>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const [token, setToken] = useState<string | null>(() => getAuthToken());
  const [user, setUser] = useState<AuthUser | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(() => Boolean(getAuthToken()));

  const clearSessionAndRedirect = useCallback(() => {
    setAuthToken(null);
    setToken(null);
    setUser(null);
    queryClient.clear();
    navigate('/login', { replace: true });
  }, [navigate, queryClient]);

  useEffect(() => {
    setUnauthorizedHandler(clearSessionAndRedirect);
    return () => setUnauthorizedHandler(null);
  }, [clearSessionAndRedirect]);

  useEffect(() => {
    const storedToken = getAuthToken();
    if (!storedToken) {
      setIsLoading(false);
      return;
    }

    let cancelled = false;

    apiClient.auth
      .me()
      .then((meUser) => {
        if (cancelled) return;
        setToken(storedToken);
        setUser(meUser);
      })
      .catch(() => {
        if (cancelled) return;
        setAuthToken(null);
        setToken(null);
        setUser(null);
      })
      .finally(() => {
        if (!cancelled) {
          setIsLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, []);

  const login = useCallback(async (credentials: AuthCredentials) => {
    const response = await apiClient.auth.login(credentials);
    setAuthToken(response.token);
    setToken(response.token);
    setUser(response.user);
    return response;
  }, []);

  const register = useCallback(async (credentials: AuthCredentials) => {
    const response = await apiClient.auth.register(credentials);
    setAuthToken(response.token);
    setToken(response.token);
    setUser(response.user);
    return response;
  }, []);

  const logout = useCallback(() => {
    clearSessionAndRedirect();
  }, [clearSessionAndRedirect]);

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      token,
      isAuthenticated: Boolean(user && token),
      isLoading,
      login,
      register,
      logout,
    }),
    [user, token, isLoading, login, register, logout],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return ctx;
}
