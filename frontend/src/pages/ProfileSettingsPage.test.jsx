import { describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import ProfileSettingsPage from './ProfileSettingsPage';
import LoginPage from './LoginPage';
import { authService } from '../services/authService';
import { apiError, renderWithProviders } from '../test/utils';

vi.mock('../services/authService', () => ({
  authService: { changePassword: vi.fn() },
}));

const inputOption = { selector: 'input' };

function renderSettings() {
  return renderWithProviders(
    <Routes>
      <Route path="/settings" element={<ProfileSettingsPage />} />
      <Route path="/login" element={<LoginPage />} />
      <Route path="/" element={<p>Home marker</p>} />
    </Routes>,
    { route: '/settings' },
  );
}

async function fillPasswords(user, { current = 'Str0ng!Pass', next = 'N3w!Passw0rd', confirm = 'N3w!Passw0rd' } = {}) {
  if (current) await user.type(screen.getByLabelText(/^Current password/i, inputOption), current);
  if (next) await user.type(screen.getByLabelText(/^New password/i, inputOption), next);
  if (confirm) await user.type(screen.getByLabelText(/^Confirm new password/i, inputOption), confirm);
}

describe('ProfileSettingsPage', () => {
  it('shows the account summary', async () => {
    renderSettings();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Profile & settings' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Ada Lovelace')).toBeInTheDocument();
    expect(screen.getByText('@ada')).toBeInTheDocument();
    expect(screen.getByText('ada@example.com')).toBeInTheDocument();
    expect(screen.getByText('Member')).toBeInTheDocument();
  });

  it('validates the new password locally before calling the API', async () => {
    const user = userEvent.setup();
    renderSettings();

    await fillPasswords(user, { next: 'Str0ng!Pass', confirm: 'Str0ng!Pass' });
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(
      await screen.findByText('Your new password must be different from your current password.'),
    ).toBeInTheDocument();
    expect(authService.changePassword).not.toHaveBeenCalled();

    await user.clear(screen.getByLabelText(/^New password/i, inputOption));
    await user.type(screen.getByLabelText(/^New password/i, inputOption), 'N3w!Passw0rd');
    await user.clear(screen.getByLabelText(/^Confirm new password/i, inputOption));
    await user.type(screen.getByLabelText(/^Confirm new password/i, inputOption), 'Mismatch1!');
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(await screen.findByText('Passwords do not match.')).toBeInTheDocument();
    expect(authService.changePassword).not.toHaveBeenCalled();
  });

  it('changes the password, clears the session and asks the user to sign in again', async () => {
    authService.changePassword.mockResolvedValue(undefined);
    const user = userEvent.setup();
    const { auth } = renderSettings();

    await fillPasswords(user);
    await user.click(screen.getByRole('button', { name: /update password/i }));

    await waitFor(() =>
      expect(authService.changePassword).toHaveBeenCalledWith({
        currentPassword: 'Str0ng!Pass',
        newPassword: 'N3w!Passw0rd',
      }),
    );
    expect(auth.clearSession).toHaveBeenCalledTimes(1);
    expect(await screen.findByRole('heading', { name: 'Welcome back' })).toBeInTheDocument();
    expect(screen.getByText('Password updated')).toBeInTheDocument();
  });

  it('shows server-side password errors next to the field', async () => {
    authService.changePassword.mockRejectedValue(
      apiError(400, 'INVALID_CURRENT_PASSWORD', 'Your current password is incorrect.', {
        data: { fieldErrors: { currentPassword: 'Your current password is incorrect.' } },
      }),
    );
    const user = userEvent.setup();
    renderSettings();

    await fillPasswords(user, { current: 'WrongPass1!' });
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(
      await screen.findByText('Your current password is incorrect.'),
    ).toBeInTheDocument();
  });

  it('shows a general error when the server rejects without field errors', async () => {
    authService.changePassword.mockRejectedValue(
      apiError(500, 'INTERNAL_ERROR', 'Something went wrong on the server.'),
    );
    const user = userEvent.setup();
    renderSettings();

    await fillPasswords(user);
    await user.click(screen.getByRole('button', { name: /update password/i }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Something went wrong on the server.',
    );
  });

  it('signs the user out', async () => {
    const user = userEvent.setup();
    const { auth } = renderSettings();

    await user.click(screen.getByRole('button', { name: /^sign out$/i }));

    await waitFor(() => expect(auth.logout).toHaveBeenCalledTimes(1));
    expect(await screen.findByText('Home marker')).toBeInTheDocument();
  });
});
