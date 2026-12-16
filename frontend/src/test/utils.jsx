import { render } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { vi } from 'vitest';
import { AuthContext } from '../context/auth-context.js';
import { ToastProvider } from '../context/ToastContext.jsx';

export const demoUser = {
  id: 7,
  username: 'ada',
  fullName: 'Ada Lovelace',
  email: 'ada@example.com',
  role: 'USER',
  createdAt: '2026-01-15T10:00:00Z',
};

export function makeAuth(overrides = {}) {
  return {
    user: demoUser,
    token: 'jwt-token',
    initializing: false,
    sessionExpired: false,
    isAuthenticated: true,
    login: vi.fn(),
    register: vi.fn(),
    logout: vi.fn().mockResolvedValue(undefined),
    clearSession: vi.fn(),
    ...overrides,
  };
}

/**
 * Renders UI inside the router, toast provider and a stubbed auth context so
 * page tests can control the signed-in user without touching the network.
 */
export function renderWithProviders(ui, { auth = {}, route = '/' } = {}) {
  const authValue = makeAuth(auth);
  const utils = render(
    <MemoryRouter initialEntries={[route]}>
      <ToastProvider>
        <AuthContext.Provider value={authValue}>{ui}</AuthContext.Provider>
      </ToastProvider>
    </MemoryRouter>,
  );
  return { ...utils, auth: authValue };
}

/** Builds an Axios-like error object carrying the backend error envelope. */
export function apiError(status, code, message, extra = {}) {
  return {
    isAxiosError: true,
    response: {
      status,
      data: { success: false, code, message, ...extra.data },
      headers: extra.headers || {},
    },
  };
}

export function makeZipFile(name = 'site.zip', size = 2048) {
  const content = new Uint8Array(Math.min(size, 16));
  const file = new File([content], name, { type: 'application/zip' });
  Object.defineProperty(file, 'size', { value: size });
  return file;
}
