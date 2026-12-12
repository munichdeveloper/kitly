'use client';

import React, { createContext, useContext, useState, useEffect } from 'react';
import { ApiClient, AuthResponse, UserResponse } from './api';

interface AuthContextType {
  user: UserResponse | null;
  token: string | null;
  login: (email: string, password: string) => Promise<{ mfaToken: string } | null>;
  loginWithMfa: (mfaToken: string, code: string) => Promise<void>;
  refreshUser: () => Promise<void>;
  signup: (username: string, email: string, password: string, firstName?: string, lastName?: string) => Promise<void>;
  logout: () => void;
  loading: boolean;
  isPlatformAdmin: () => boolean;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<UserResponse | null>(null);
  const [token, setToken] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    // Check for stored token on mount
    const storedToken = localStorage.getItem('token');
    if (storedToken) {
      setToken(storedToken);
      loadUser();
    } else {
      setLoading(false);
    }

    // Event-Listener für 403-Fehler (unauthorized)
    const handleUnauthorized = () => {
      setToken(null);
      setUser(null);
    };

    window.addEventListener('unauthorized', handleUnauthorized);

    return () => {
      window.removeEventListener('unauthorized', handleUnauthorized);
    };
  }, []);

  const loadUser = async () => {
    try {
      console.log('Loading user...');
      const userData = await ApiClient.getCurrentUser();
      console.log('User loaded:', userData);
      setUser(userData);
      return userData;
    } catch (error) {
      console.error('Failed to load user:', error);
      localStorage.removeItem('token');
      document.cookie = 'token=; path=/; expires=Thu, 01 Jan 1970 00:00:01 GMT';
      setToken(null);
      return null;
    } finally {
      setLoading(false);
    }
  };

  const completeLogin = async (response: AuthResponse) => {
    localStorage.setItem('token', response.token);
    // Set cookie for middleware
    document.cookie = `token=${response.token}; path=/; max-age=86400; SameSite=Strict`;
    setToken(response.token);
    const user = await loadUser();
    if (!user) {
      throw new Error('Failed to load user profile');
    }
  };

  // Returns { mfaToken } when a second step is required, otherwise null after logging in.
  const login = async (email: string, password: string) => {
    setLoading(true);
    try {
      const response = await ApiClient.login({ email, password });
      if ('mfaRequired' in response && response.mfaRequired) {
        setLoading(false);
        return { mfaToken: response.mfaToken };
      }
      await completeLogin(response as AuthResponse);
      return null;
    } catch (error) {
      console.error('Login failed:', error);
      setLoading(false);
      throw error;
    }
  };

  const loginWithMfa = async (mfaToken: string, code: string) => {
    setLoading(true);
    try {
      const response = await ApiClient.loginWithMfa(mfaToken, code);
      await completeLogin(response);
    } catch (error) {
      console.error('2FA login failed:', error);
      setLoading(false);
      throw error;
    }
  };

  const refreshUser = async () => {
    await loadUser();
  };

  const signup = async (username: string, email: string, password: string, firstName?: string, lastName?: string) => {
    try {
      const response: AuthResponse = await ApiClient.signup({
        username,
        email,
        password,
        firstName,
        lastName,
      });

      // Wenn kein Token zurückgegeben wird, ist E-Mail-Verifizierung aktiviert
      if (!response.token) {
        // Keine weitere Aktion - Benutzer muss E-Mail bestätigen
        return;
      }

      // Ansonsten normale Anmeldung
      localStorage.setItem('token', response.token);
      // Set cookie for middleware
      document.cookie = `token=${response.token}; path=/; max-age=86400; SameSite=Strict`;
      setToken(response.token);
      await loadUser();
    } catch (error) {
      console.error('Signup failed:', error);
      throw error;
    }
  };

  const logout = () => {
    localStorage.removeItem('token');
    // Clear cookie
    document.cookie = 'token=; path=/; expires=Thu, 01 Jan 1970 00:00:01 GMT';
    setToken(null);
    setUser(null);
  };

  const isPlatformAdmin = () => {
    return user?.roles?.includes('ROLE_PLATFORM_ADMIN') ?? false;
  };

  return (
    <AuthContext.Provider value={{ user, token, login, loginWithMfa, refreshUser, signup, logout, loading, isPlatformAdmin }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (context === undefined) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
}
