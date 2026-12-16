import { useCallback, useEffect, useMemo, useState } from 'react';
import { authService } from '../services/authService';
import { setUnauthorizedHandler } from '../services/api';
import { STORAGE_KEYS } from '../utils/constants';
import { AuthContext } from './auth-context.js';

/**
 * Session state: the JWT and user summary live in localStorage under the
 * `zeno.` prefix. On startup a stored token is validated against
 * `GET /api/auth/me`; any 401 clears the session.
 */

function readStoredToken() {
  try {
    return localStorage.getItem(STORAGE_KEYS.token);
  } catch {
    return null;
  }
}

function persistSession(data) {
  try {
    localStorage.setItem(STORAGE_KEYS.token, data.accessToken);
    localStorage.setItem(STORAGE_KEYS.user, JSON.stringify(data.user));
  } catch {
    // Storage unavailable: the session still works for the current tab.
  }
}

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [token, setToken] = useState(() => readStoredToken());
  const [initializing, setInitializing] = useState(() => Boolean(readStoredToken()));
  const [sessionExpired, setSessionExpired] = useState(false);

  const clearSession = useCallback(({ expired = false } = {}) => {
    try {
      localStorage.removeItem(STORAGE_KEYS.token);
      localStorage.removeItem(STORAGE_KEYS.user);
    } catch {
      // Nothing to clear.
    }
    setToken(null);
    setUser(null);
    setSessionExpired(expired === true);
  }, []);

  // Validate a stored token once on startup.
  useEffect(() => {
    if (!readStoredToken()) {
      return undefined;
    }
    let cancelled = false;
    authService
      .me()
      .then((profile) => {
        if (cancelled) return;
        setUser(profile);
        try {
          localStorage.setItem(STORAGE_KEYS.user, JSON.stringify(profile));
        } catch {
          // Ignore storage failures.
        }
      })
      .catch((error) => {
        if (cancelled) return;
        // A rejected stored token (401) is reported as an expired session so the
        // sign-in page can explain why the user was signed out.
        clearSession({ expired: error?.response?.status === 401 });
      })
      .finally(() => {
        if (!cancelled) {
          setInitializing(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [clearSession]);

  // The Axios interceptor calls this when an authenticated request returns 401.
  useEffect(() => {
    setUnauthorizedHandler(() => {
      clearSession();
      setSessionExpired(true);
    });
    return () => setUnauthorizedHandler(null);
  }, [clearSession]);

  const establishSession = useCallback((data) => {
    persistSession(data);
    setToken(data.accessToken);
    setUser(data.user);
    setSessionExpired(false);
    return data.user;
  }, []);

  const login = useCallback(
    async (identifier, password) => {
      const data = await authService.login({ identifier: identifier.trim(), password });
      return establishSession(data);
    },
    [establishSession],
  );

  const register = useCallback(
    async (payload) => {
      const data = await authService.register(payload);
      return establishSession(data);
    },
    [establishSession],
  );

  const logout = useCallback(async () => {
    try {
      if (readStoredToken()) {
        await authService.logout();
      }
    } catch {
      // Revocation is best-effort: the local session is always cleared.
    } finally {
      clearSession();
    }
  }, [clearSession]);

  const value = useMemo(
    () => ({
      user,
      token,
      initializing,
      sessionExpired,
      isAuthenticated: Boolean(user && token),
      login,
      register,
      logout,
      clearSession,
    }),
    [user, token, initializing, sessionExpired, login, register, logout, clearSession],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
