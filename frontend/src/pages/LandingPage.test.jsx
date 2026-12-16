import { describe, expect, it } from 'vitest';
import { screen } from '@testing-library/react';
import { Route, Routes } from 'react-router-dom';
import LandingPage from './LandingPage';
import { PublicLayout } from '../layouts/PublicLayout';
import { renderWithProviders } from '../test/utils';

function renderLanding(auth = {}) {
  return renderWithProviders(
    <Routes>
      <Route element={<PublicLayout />}>
        <Route path="/" element={<LandingPage />} />
      </Route>
    </Routes>,
    { route: '/', auth },
  );
}

describe('LandingPage', () => {
  it('presents the product to guests with sign-up calls to action', () => {
    renderLanding({ isAuthenticated: false, user: null, token: null });

    expect(
      screen.getByRole('heading', { level: 1, name: /single ZIP upload/i }),
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: /takes uploads seriously/i })).toBeInTheDocument();
    expect(screen.getByText('Strict archive validation')).toBeInTheDocument();
    expect(screen.getByText('Immutable releases')).toBeInTheDocument();

    const startLinks = screen.getAllByRole('link', { name: /start publishing/i });
    expect(startLinks.length).toBeGreaterThan(0);
    startLinks.forEach((link) => expect(link).toHaveAttribute('href', '/register'));

    expect(screen.getByRole('link', { name: 'Sign in' })).toHaveAttribute('href', '/login');
    expect(screen.getByRole('link', { name: /already have an account/i })).toHaveAttribute(
      'href',
      '/login',
    );
  });

  it('points authenticated visitors to their dashboard and upload page', () => {
    renderLanding();

    expect(screen.getAllByRole('link', { name: /open your dashboard/i })[0]).toHaveAttribute(
      'href',
      '/dashboard',
    );
    expect(screen.getByRole('link', { name: /upload a website/i })).toHaveAttribute(
      'href',
      '/upload',
    );
    expect(screen.queryByRole('link', { name: 'Sign in' })).not.toBeInTheDocument();
  });
});
