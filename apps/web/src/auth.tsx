import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { api, hasAccessToken, setAccessToken } from "./api";

export type Me = {
  accountId: string;
  personId: string;
  username: string;
  displayName: string;
  roles: string[];
  permissions: string[];
  mustChangePassword: boolean;
  permissionCatalogSize: number;
};

type LoginResponse = {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  mustChangePassword: boolean;
};

type AuthState = {
  me: Me | null;
  loading: boolean;
  error: string | null;
  can: (permission: string) => boolean;
  login: (username: string, password: string) => Promise<void>;
  logout: () => Promise<void>;
  reload: () => Promise<void>;
};

const AuthContext = createContext<AuthState | null>(null);

export function AuthProvider({ children }: { children: () => ReactNode | ReactNode }) {
  const [me, setMe] = useState<Me | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const reload = useCallback(async () => {
    if (!hasAccessToken()) {
      setMe(null);
      setLoading(false);
      return;
    }
    try {
      const profile = await api<Me>("/api/v1/auth/me");
      setMe(profile);
      setError(null);
    } catch {
      setAccessToken(null);
      setMe(null);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void (async () => {
      if (hasAccessToken()) {
        await reload();
        return;
      }
      try {
        const response = await fetch("/api/v1/auth/refresh", { method: "POST", credentials: "include" });
        if (response.ok) {
          const body = (await response.json()) as { accessToken?: string };
          if (body.accessToken) {
            setAccessToken(body.accessToken);
            await reload();
            return;
          }
        }
      } catch {
        // 未登录态
      }
      setLoading(false);
    })();
  }, [reload]);

  const login = useCallback(async (username: string, password: string) => {
    setError(null);
    try {
      const body = await api<LoginResponse>("/api/v1/auth/login", {
        method: "POST",
        body: JSON.stringify({ username, password }),
      });
      setAccessToken(body.accessToken);
      await reload();
    } catch (loginError) {
      const message = loginError instanceof Error ? loginError.message : "登录失败";
      setError(message);
      throw loginError;
    }
  }, [reload]);

  const logout = useCallback(async () => {
    try {
      await api<void>("/api/v1/auth/logout", { method: "POST" });
    } finally {
      setAccessToken(null);
      setMe(null);
    }
  }, []);

  const can = useCallback(
    (permission: string) => me?.permissions.includes(permission) ?? false,
    [me],
  );

  const value = useMemo<AuthState>(
    () => ({ me, loading, error, can, login, logout, reload }),
    [me, loading, error, can, login, logout, reload],
  );

  return <AuthContext.Provider value={value}>{children()}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth 必须在 AuthProvider 内使用");
  }
  return context;
}