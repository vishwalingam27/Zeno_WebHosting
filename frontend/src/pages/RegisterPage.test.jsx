import { describe, expect, it } from 'vitest';
import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import RegisterPage from './RegisterPage';
import { apiError, demoUser, renderWithProviders } from '../test/utils';

const inputOption = { selector: 'input' };

function renderRegister() {
  return renderWithProviders(
    <Routes>
      <Route path="/register" element={<RegisterPage />} />
      <Route path="/login" element={<p>Login marker</p>} />
      <Route path="/dashboard" element={<p>Dashboard marker</p>} />
    </Routes>,
    { route: '/register', auth: { isAuthenticated: false, user: null, token: null } },
  );
}

async function fillValidForm(user, { confirmPassword = 'Str0ng!Pass' } = {}) {
  await user.type(screen.getByLabelText(/^Full name/i, inputOption), 'Ada Lovelace');
  await user.type(screen.getByLabelText(/^Username/i, inputOption), 'Ada_Lovelace');
  await user.type(screen.getByLabelText(/^Email/i, inputOption), 'Ada@Example.com');
  await user.type(screen.getByLabelText(/^Password/i, inputOption), 'Str0ng!Pass');
  await user.type(screen.getByLabelText(/^Confirm password/i, inputOption), confirmPassword);
}

describe('RegisterPage', () => {
  it('updates the password checklist as the user types', async () => {
    const user = userEvent.setup();
    renderRegister();
    const checklist = screen.getByRole('list', { name: /password requirements/i });

    expect(within(checklist).getByText(/8–64 characters/)).toHaveTextContent('not met');

    await user.type(screen.getByLabelText(/^Password/i, inputOption), 'Str0ng!Pass');

    expect(within(checklist).getByText(/8–64 characters/)).toHaveTextContent('met');
    expect(within(checklist).getByText(/One uppercase letter/)).toHaveTextContent('met');
    expect(within(checklist).getByText(/One special character/)).toHaveTextContent('met');
  });

  it('rejects weak passwords and mismatched confirmation without calling the API', async () => {
    const user = userEvent.setup();
    const { auth } = renderRegister();

    await user.type(screen.getByLabelText(/^Full name/i, inputOption), 'Ada Lovelace');
    await user.type(screen.getByLabelText(/^Username/i, inputOption), 'ada_lovelace');
    await user.type(screen.getByLabelText(/^Email/i, inputOption), 'ada@example.com');
    await user.type(screen.getByLabelText(/^Password/i, inputOption), 'weakpass');
    await user.type(screen.getByLabelText(/^Confirm password/i, inputOption), 'different');
    await user.click(screen.getByRole('button', { name: /create account/i }));

    expect(await screen.findByText(/Password must be 8–64 characters/)).toBeInTheDocument();
    expect(screen.getByText('Passwords do not match.')).toBeInTheDocument();
    expect(auth.register).not.toHaveBeenCalled();
  });

  it('validates the username format', async () => {
    const user = userEvent.setup();
    renderRegister();
    await user.type(screen.getByLabelText(/^Username/i, inputOption), '1bad name');
    await user.click(screen.getByRole('button', { name: /create account/i }));
    expect(
      await screen.findByText(/Username must be 3–30 characters/),
    ).toBeInTheDocument();
  });

  it('registers with normalized values and navigates to the dashboard', async () => {
    const user = userEvent.setup();
    const { auth } = renderRegister();
    auth.register.mockResolvedValue(demoUser);

    await fillValidForm(user);
    await user.click(screen.getByRole('button', { name: /create account/i }));

    expect(await screen.findByText('Dashboard marker')).toBeInTheDocument();
    expect(auth.register).toHaveBeenCalledWith({
      fullName: 'Ada Lovelace',
      username: 'ada_lovelace',
      email: 'ada@example.com',
      password: 'Str0ng!Pass',
    });
  });

  it('maps server-side field conflicts and general errors', async () => {
    const user = userEvent.setup();
    const { auth } = renderRegister();
    auth.register.mockRejectedValue(
      apiError(409, 'EMAIL_TAKEN', 'An account with that email address already exists.', {
        data: { fieldErrors: { email: 'An account with that email address already exists.' } },
      }),
    );

    await fillValidForm(user);
    await user.click(screen.getByRole('button', { name: /create account/i }));

    expect(
      await screen.findAllByText('An account with that email address already exists.'),
    ).not.toHaveLength(0);
    expect(screen.queryByText('Dashboard marker')).not.toBeInTheDocument();
  });
});
