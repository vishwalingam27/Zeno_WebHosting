import { describe, expect, it, vi } from 'vitest';
import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import DashboardPage from './DashboardPage';
import { websiteService } from '../services/websiteService';
import { apiError, renderWithProviders } from '../test/utils';

vi.mock('../services/websiteService', () => ({
  websiteService: { getDashboard: vi.fn() },
}));

const DASHBOARD = {
  totalWebsites: 4,
  publishedWebsites: 2,
  failedWebsites: 1,
  inProgressWebsites: 0,
  recentDeployments: [
    {
      deploymentId: 11,
      websiteId: 3,
      projectName: 'Portfolio',
      projectSlug: 'portfolio',
      version: 2,
      status: 'PUBLISHED',
      uploadedAt: new Date(Date.now() - 5 * 60 * 1000).toISOString(),
      deployedAt: new Date(Date.now() - 4 * 60 * 1000).toISOString(),
    },
    {
      deploymentId: 10,
      websiteId: 4,
      projectName: 'Broken Site',
      projectSlug: 'broken-site',
      version: 1,
      status: 'FAILED',
      uploadedAt: new Date(Date.now() - 60 * 60 * 1000).toISOString(),
      deployedAt: null,
    },
  ],
};

function statCard(hint) {
  return within(screen.getByText(hint).closest('div.rounded-xl'));
}

describe('DashboardPage', () => {
  it('shows summary counts, quick actions and recent deployments', async () => {
    websiteService.getDashboard.mockResolvedValue(DASHBOARD);
    renderWithProviders(<DashboardPage />);

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Welcome back, Ada' }),
    ).toBeInTheDocument();

    expect(statCard('Projects in your account').getByText('4')).toBeInTheDocument();
    expect(statCard('Currently live').getByText('2')).toBeInTheDocument();
    expect(statCard('Need attention').getByText('1')).toBeInTheDocument();
    expect(statCard('Uploading, validating or deploying').getByText('0')).toBeInTheDocument();

    expect(screen.getByText('Portfolio')).toBeInTheDocument();
    expect(screen.getByText(/Version 2 ·/)).toBeInTheDocument();
    expect(screen.getByText('Broken Site')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Portfolio Version 2/i })).toHaveAttribute(
      'href',
      '/websites/3',
    );

    expect(screen.getByRole('link', { name: /upload website/i })).toHaveAttribute('href', '/upload');
    expect(screen.getByRole('link', { name: /view all/i })).toHaveAttribute('href', '/websites');
  });

  it('shows onboarding guidance when there are no deployments yet', async () => {
    websiteService.getDashboard.mockResolvedValue({
      totalWebsites: 0,
      publishedWebsites: 0,
      failedWebsites: 0,
      inProgressWebsites: 0,
      recentDeployments: [],
    });
    renderWithProviders(<DashboardPage />);

    expect(await screen.findByText('No deployments yet')).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: /upload your first website/i }),
    ).toHaveAttribute('href', '/upload');
  });

  it('shows an error state and recovers when the user retries', async () => {
    websiteService.getDashboard
      .mockRejectedValueOnce(apiError(500, 'INTERNAL_ERROR', 'Something went wrong on the server.'))
      .mockResolvedValueOnce(DASHBOARD);
    const user = userEvent.setup();
    renderWithProviders(<DashboardPage />);

    expect(await screen.findByText("We couldn't load your dashboard")).toBeInTheDocument();
    expect(screen.getByText('Something went wrong on the server.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /try again/i }));

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Welcome back, Ada' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Portfolio')).toBeInTheDocument();
  });

  it('refreshes the data when Refresh is clicked', async () => {
    websiteService.getDashboard
      .mockResolvedValueOnce(DASHBOARD)
      .mockResolvedValueOnce({ ...DASHBOARD, totalWebsites: 5, recentDeployments: [] });
    const user = userEvent.setup();
    renderWithProviders(<DashboardPage />);

    await screen.findByText('Portfolio');
    await user.click(screen.getByRole('button', { name: /refresh/i }));

    expect(await screen.findByText('No deployments yet')).toBeInTheDocument();
    expect(statCard('Projects in your account').getByText('5')).toBeInTheDocument();
  });
});
