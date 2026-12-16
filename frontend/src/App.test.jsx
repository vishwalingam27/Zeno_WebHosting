import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import AppRoutes from './routes/AppRoutes';
import { AuthProvider } from './context/AuthContext';
import { ToastProvider } from './context/ToastContext';
import { authService } from './services/authService';
import { websiteService } from './services/websiteService';
import { demoUser } from './test/utils';

vi.mock('./services/authService', () => ({
  authService: {
    register: vi.fn(),
    login: vi.fn(),
    logout: vi.fn(),
    me: vi.fn(),
    changePassword: vi.fn(),
  },
}));

vi.mock('./services/websiteService', () => ({
  websiteService: {
    getDashboard: vi.fn(),
    listWebsites: vi.fn(),
    getWebsite: vi.fn(),
    updateWebsite: vi.fn(),
    deleteWebsite: vi.fn(),
    listDeployments: vi.fn(),
    getStatus: vi.fn(),
    uploadWebsite: vi.fn(),
  },
}));

const EMPTY_DASHBOARD = {
  totalWebsites: 0,
  publishedWebsites: 0,
  failedWebsites: 0,
  inProgressWebsites: 0,
  recentDeployments: [],
};

function renderApp(initialEntry = '/') {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <ToastProvider>
        <AuthProvider>
          <AppRoutes />
        </AuthProvider>
      </ToastProvider>
    </MemoryRouter>,
  );
}

describe('application routing and session handling', () => {
  it('renders the landing page for guests', () => {
    renderApp('/');
    expect(
      screen.getByRole('heading', { level: 1, name: /single ZIP upload/i }),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Sign in' })).toHaveAttribute('href', '/login');
    expect(screen.getAllByRole('link', { name: /get started/i }).length).toBeGreaterThan(0);
    expect(authService.me).not.toHaveBeenCalled();
  });

  it('shows the not-found page for unknown routes', () => {
    renderApp('/this/page/does-not-exist');
    expect(
      screen.getByRole('heading', { name: /couldn't find that page/i }),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /back to home/i })).toHaveAttribute('href', '/');
  });

  it('redirects guests to sign in and returns them to the requested page afterwards', async () => {
    authService.login.mockResolvedValue({
      accessToken: 'jwt-1',
      tokenType: 'Bearer',
      expiresAt: '2026-12-31T00:00:00Z',
      user: demoUser,
    });
    websiteService.listWebsites.mockResolvedValue({
      content: [],
      page: 0,
      size: 12,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
    });
    const user = userEvent.setup();
    renderApp('/websites');

    expect(await screen.findByRole('heading', { name: /welcome back/i })).toBeInTheDocument();

    await user.type(screen.getByLabelText(/email or username/i), 'ada@example.com');
    await user.type(screen.getByLabelText(/^password/i), 'Str0ng!Pass');
    await user.click(screen.getByRole('button', { name: /^sign in$/i }));

    expect(
      await screen.findByRole('heading', { level: 1, name: /my websites/i }),
    ).toBeInTheDocument();
    expect(authService.login).toHaveBeenCalledWith({
      identifier: 'ada@example.com',
      password: 'Str0ng!Pass',
    });
    expect(localStorage.getItem('zeno.token')).toBe('jwt-1');
  });

  it('restores a session from a stored token', async () => {
    localStorage.setItem('zeno.token', 'stored-token');
    authService.me.mockResolvedValue(demoUser);
    websiteService.getDashboard.mockResolvedValue({
      ...EMPTY_DASHBOARD,
      totalWebsites: 3,
      publishedWebsites: 2,
      inProgressWebsites: 1,
    });
    renderApp('/dashboard');

    expect(
      await screen.findByRole('heading', { name: /welcome back, ada/i }),
    ).toBeInTheDocument();
    expect(authService.me).toHaveBeenCalledTimes(1);
    expect(await screen.findByText('No deployments yet')).toBeInTheDocument();
  });

  it('clears an invalid stored token and asks the user to sign in again', async () => {
    localStorage.setItem('zeno.token', 'expired-token');
    authService.me.mockRejectedValue({
      response: { status: 401, data: { success: false, code: 'UNAUTHENTICATED', message: 'Token expired.' } },
    });
    renderApp('/dashboard');

    expect(await screen.findByRole('heading', { name: /welcome back/i })).toBeInTheDocument();
    expect(localStorage.getItem('zeno.token')).toBeNull();
    expect(screen.getByText('Your session has expired')).toBeInTheDocument();
  });

  it('sends signed-in users away from the sign-in page', async () => {
    localStorage.setItem('zeno.token', 'stored-token');
    authService.me.mockResolvedValue(demoUser);
    websiteService.getDashboard.mockResolvedValue(EMPTY_DASHBOARD);
    renderApp('/login');

    expect(
      await screen.findByRole('heading', { name: /welcome back, ada/i }),
    ).toBeInTheDocument();
  });
});
