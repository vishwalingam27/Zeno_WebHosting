import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import { AppLayout } from './AppLayout';
import { renderWithProviders } from '../test/utils';

function renderShell(route = '/dashboard') {
  return renderWithProviders(
    <Routes>
      <Route element={<AppLayout />}>
        <Route path="/dashboard" element={<p>Dashboard content</p>} />
        <Route path="/websites" element={<p>Websites content</p>} />
        <Route path="/settings" element={<p>Settings content</p>} />
      </Route>
      <Route path="/" element={<p>Home marker</p>} />
    </Routes>,
    { route },
  );
}

describe('AppLayout', () => {
  it('renders the navigation and the signed-in user', () => {
    renderShell();

    expect(screen.getByText('Dashboard content')).toBeInTheDocument();
    const nav = screen.getByRole('navigation', { name: /main navigation/i });
    expect(nav).toBeInTheDocument();

    const links = screen.getAllByRole('link', { name: /my websites/i });
    links.forEach((link) => expect(link).toHaveAttribute('href', '/websites'));

    expect(screen.getAllByRole('link', { name: /dashboard/i })[0]).toHaveAttribute(
      'aria-current',
      'page',
    );
    expect(screen.getByRole('link', { name: /upload website/i })).toHaveAttribute('href', '/upload');
    expect(screen.getByRole('link', { name: /profile & settings/i })).toHaveAttribute(
      'href',
      '/settings',
    );
    expect(screen.getByText('Ada Lovelace')).toBeInTheDocument();
    expect(screen.getByText('@ada')).toBeInTheDocument();
  });

  it('opens and closes the mobile navigation drawer', async () => {
    const user = userEvent.setup();
    renderShell();

    const toggle = screen.getByRole('button', { name: /open navigation/i });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');

    await user.click(toggle);
    expect(toggle).toHaveAttribute('aria-expanded', 'true');

    await user.click(screen.getByRole('button', { name: /close navigation/i }));
    expect(toggle).toHaveAttribute('aria-expanded', 'false');

    await user.click(toggle);
    await user.keyboard('{Escape}');
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
  });

  it('closes the drawer after navigating', async () => {
    const user = userEvent.setup();
    renderShell();

    const toggle = screen.getByRole('button', { name: /open navigation/i });
    await user.click(toggle);
    const nav = screen.getByRole('navigation', { name: /main navigation/i });
    await user.click(withinNav(nav, 'My websites'));

    expect(await screen.findByText('Websites content')).toBeInTheDocument();
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
  });

  it('signs the user out and returns to the landing page', async () => {
    const user = userEvent.setup();
    const { auth } = renderShell();

    await user.click(screen.getByRole('button', { name: /sign out/i }));

    await waitFor(() => expect(auth.logout).toHaveBeenCalledTimes(1));
    expect(await screen.findByText('Home marker')).toBeInTheDocument();
    expect(await screen.findByText('You have been signed out.')).toBeInTheDocument();
  });
});

function withinNav(nav, name) {
  return Array.from(nav.querySelectorAll('a')).find((link) => link.textContent.trim() === name);
}
