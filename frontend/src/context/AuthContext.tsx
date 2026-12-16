import { createContext, useContext, useEffect, useState } from "react";
import type { ReactNode } from "react";
import {
  login as apiLogin,
  register as apiRegister,
  getToken,
  setToken,
  clearToken,
  getCurrentUser,
} from "../services/api";
import type { LoginRequest, RegisterRequest, UserResponse } from "../types/api";

interface AuthContextValue {
  isAuthenticated: boolean;
  user: UserResponse | null;
  login: (payload: LoginRequest) => Promise<void>;
  register: (payload: RegisterRequest) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(
    () => getToken() !== null,
  );
  const [user, setUser] = useState<UserResponse | null>(null);

  useEffect(() => {
    if (!isAuthenticated) {
      setUser(null);
      return;
    }
    let cancelled = false;
    getCurrentUser()
      .then((u) => {
        if (!cancelled) setUser(u);
      })
      .catch(() => {
        if (!cancelled) setUser(null);
      });
    return () => {
      cancelled = true;
    };
  }, [isAuthenticated]);

  async function login(payload: LoginRequest) {
    const response = await apiLogin(payload);
    setToken(response.token);
    setIsAuthenticated(true);
  }

  async function register(payload: RegisterRequest) {
    const response = await apiRegister(payload);
    setToken(response.token);
    setIsAuthenticated(true);
  }

  function logout() {
    clearToken();
    setIsAuthenticated(false);
    setUser(null);
  }

  const value: AuthContextValue = { isAuthenticated, user, login, register, logout };

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (context === undefined) {
    throw new Error("useAuth must be used within an AuthProvider");
  }
  return context;
}