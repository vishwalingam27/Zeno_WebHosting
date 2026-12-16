import { describe, expect, it } from 'vitest';
import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import LoginPage from './LoginPage';
import { apiError, demoUser, renderWithProviders } from '../test/utils';

function renderLogin({ state, auth } = {}) {
  return renderWithProviders(
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<p>Register marker</p>} />
      <Route path="/dashboard" element={<p>Dashboard marker</p>} />
      <Route path="/websites" element={<p>Websites marker</p>} />
      <Route path="/websites/:id" element={<p>Website details marker</p>} />
    </Routes>,
    { route: { pathname: '/login', state }, auth: { isAuthenticated: false, user: null, token: null, ...auth } },
  );
}

describe('LoginPage', () => {
  it('validates required fields before calling the API', async () => {
    const user = userEvent.setup();
    const { auth } = renderLogin();

    await user.click(screen.getByRole('button', { name: /^sign in$/i }));

    expect(await screen.findByText('Enter your email or username.')).toBeInTheDocument();
    expect(screen.getByText('Password is required.')).toBeInTheDocument();
    expect(auth.login).not.toHaveBeenCalled();
  });

  it('signs in and returns to the originally requested page', async () => {
    const user = userEvent.setup();
    const { auth } = renderLogin({
      state: { from: { pathname: '/websites/12', search: '?tab=deployments', hash: '#top' } },
    });
    auth.login.mockResolvedValue(demoUser);

    await user.type(screen.getByLabelText(/email or username/i), '  ada@example.com ');
    await user.type(screen.getByLabelText(/^password/i), 'Str0ng!Pass');
    await user.click(screen.getByRole('button', { name: /^sign in$/i }));

    expect(await screen.findByText('Website details marker')).toBeInTheDocument();
    expect(auth.login).toHaveBeenCalledWith('ada@example.com', 'Str0ng!Pass');
  });

  it('navigates to the dashboard after a normal sign-in', async () => {
    const user = userEvent.setup();
    const { auth } = renderLogin();
    auth.login.mockResolvedValue(demoUser);

    await user.type(screen.getByLabelText(/email or username/i), 'ada');
    await user.type(screen.getByLabelText(/^password/i), 'Str0ng!Pass');
    await user.click(screen.getByRole('button', { name: /^sign in$/i }));

    expect(await screen.findByText('Dashboard marker')).toBeInTheDocument();
  });

  it('shows the backend error message for invalid credentials', async () => {
    const user = userEvent.setup();
    const { auth } = renderLogin();
    auth.login.mockRejectedValue(
      apiError(401, 'INVALID_CREDENTIALS', 'Invalid email/username or password.'),
    );

    await user.type(screen.getByLabelText(/email or username/i), 'ada');
    await user.type(screen.getByLabelText(/^password/i), 'WrongPass1!');
    await user.click(screen.getByRole('button', { name: /^sign in$/i }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Invalid email/username or password.',
    );
    expect(screen.queryByText('Dashboard marker')).not.toBeInTheDocument();
  });

  it('maps field errors returned by the backend', async () => {
    const user = userEvent.setup();
    const { auth } = renderLogin();
    auth.login.mockRejectedValue(
      apiError(400, 'VALIDATION_FAILED', 'Validation failed.', {
        data: { fieldErrors: { identifier: 'Email or username is too long' } },
      }),
    );

    await user.type(screen.getByLabelText(/email or username/i), 'ada');
    await user.type(screen.getByLabelText(/^password/i), 'WrongPass1!');
    await user.click(screen.getByRole('button', { name: /^sign in$/i }));

    expect(await screen.findByText('Email or username is too long')).toBeInTheDocument();
  });

  it('includes the retry delay when rate limited', async () => {
    const user = userEvent.setup();
    const { auth } = renderLogin();
    auth.login.mockRejectedValue(
      apiError(429, 'RATE_LIMIT_EXCEEDED', 'Too many requests. Please wait a moment and try again.', {
        headers: { 'retry-after': '42' },
      }),
    );

    await user.type(screen.getByLabelText(/email or username/i), 'ada');
    await user.type(screen.getByLabelText(/^password/i), 'WrongPass1!');
    await user.click(screen.getByRole('button', { name: /^sign in$/i }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Try again in 42 seconds.');
  });

  it('explains why the user was signed out', () => {
    renderLogin({ state: { reason: 'expired' } });
    expect(screen.getByText('Your session has expired')).toBeInTheDocument();
  });

  it('links to the registration page', () => {
    renderLogin();
    expect(screen.getByRole('link', { name: /create an account/i })).toHaveAttribute(
      'href',
      '/register',
    );
  });
});
