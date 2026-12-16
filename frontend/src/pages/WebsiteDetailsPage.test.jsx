import { describe, expect, it, vi } from 'vitest';
import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import WebsiteDetailsPage from './WebsiteDetailsPage';
import { websiteService } from '../services/websiteService';
import { apiError, renderWithProviders } from '../test/utils';

vi.mock('../utils/constants', async (importOriginal) => {
  const actual = await importOriginal();
  return { ...actual, DETAILS_POLL_INTERVAL_MS: 5 };
});

vi.mock('../services/websiteService', () => ({
  websiteService: {
    getWebsite: vi.fn(),
    listDeployments: vi.fn(),
    getStatus: vi.fn(),
    updateWebsite: vi.fn(),
    deleteWebsite: vi.fn(),
  },
}));

function renderDetails(id = 3) {
  return renderWithProviders(
    <Routes>
      <Route path="/websites/:id" element={<WebsiteDetailsPage />} />
      <Route path="/websites" element={<p>Websites list marker</p>} />
      <Route path="/upload" element={<p>Upload marker</p>} />
    </Routes>,
    { route: `/websites/${id}` },
  );
}

const inputOption = { selector: 'input' };

const WEBSITE = {
  id: 3,
  projectName: 'Portfolio',
  projectSlug: 'portfolio',
  description: 'My personal site',
  status: 'PUBLISHED',
  url: '/sites/ada/portfolio/',
  entryFile: 'index.html',
  createdAt: '2026-01-10T10:00:00Z',
  updatedAt: '2026-06-10T10:00:00Z',
};

const LIVE_DEPLOYMENT = {
  id: 12,
  deploymentVersion: 2,
  status: 'PUBLISHED',
  uploadedAt: '2026-06-10T09:55:00Z',
  deployedAt: '2026-06-10T09:56:00Z',
  fileCount: 12,
  totalSize: 2048,
  errorMessage: null,
  active: true,
};

const FAILED_DEPLOYMENT = {
  id: 11,
  deploymentVersion: 1,
  status: 'FAILED',
  uploadedAt: '2026-06-01T09:55:00Z',
  deployedAt: null,
  fileCount: null,
  totalSize: null,
  errorMessage: 'Missing index.html.',
  active: false,
};

const STATUS = {
  websiteId: 3,
  status: 'PUBLISHED',
  activeVersion: 2,
  live: true,
  latestDeployment: LIVE_DEPLOYMENT,
};

const LIVE_URL = 'http://localhost:8080/sites/ada/portfolio/';

function mockLoadedSite(overrides = {}) {
  websiteService.getWebsite.mockResolvedValue(overrides.website || WEBSITE);
  websiteService.listDeployments.mockResolvedValue(
    overrides.deployments || [LIVE_DEPLOYMENT, FAILED_DEPLOYMENT],
  );
  websiteService.getStatus.mockResolvedValue(overrides.status || STATUS);
}

describe('WebsiteDetailsPage', () => {
  it('shows the live overview, hosted URL and deployment history', async () => {
    mockLoadedSite();
    renderDetails();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Portfolio' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Deployment status')).toBeInTheDocument();
    expect(screen.getAllByText('Published').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Version 2').length).toBeGreaterThan(0);
    expect(screen.getByText('index.html')).toBeInTheDocument();
    expect(screen.getByText('12 files · 2 KB')).toBeInTheDocument();
    expect(screen.getByText(LIVE_URL)).toBeInTheDocument();
    expect(screen.getAllByText('My personal site').length).toBeGreaterThan(0);
    expect(screen.getByText('portfolio')).toBeInTheDocument();
    expect(screen.getByText(/2 deployments · newest first/)).toBeInTheDocument();

    expect(screen.getByText('Version 1')).toBeInTheDocument();
    expect(screen.getAllByText('Active release').length).toBeGreaterThan(0);
    expect(screen.getByText(/Deployment failed:/)).toBeInTheDocument();
    expect(screen.getByText(/Missing index.html/)).toBeInTheDocument();

    const openSite = screen.getByRole('link', { name: /open site/i });
    expect(openSite).toHaveAttribute('href', LIVE_URL);
    expect(openSite).toHaveAttribute('target', '_blank');
    expect(openSite).toHaveAttribute('rel', 'noopener noreferrer');
    expect(screen.getByRole('link', { name: /upload new version/i })).toHaveAttribute(
      'href',
      '/upload?websiteId=3',
    );
    expect(screen.getByRole('button', { name: 'Edit' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Delete' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /refresh website details/i })).toBeInTheDocument();

    const user = userEvent.setup();
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    await user.click(screen.getByRole('button', { name: 'Copy' }));

    expect(writeText).toHaveBeenCalledWith(LIVE_URL);
    expect(await screen.findByRole('button', { name: 'Copied' })).toBeInTheDocument();
    expect(screen.getByText('Website URL copied to the clipboard.')).toBeInTheDocument();
  });

  it('keeps a previously published release live when the latest deployment fails', async () => {
    const failedLatest = {
      ...FAILED_DEPLOYMENT,
      id: 13,
      deploymentVersion: 3,
      uploadedAt: '2026-06-12T09:55:00Z',
      errorMessage: 'Archive contains an executable file.',
    };
    mockLoadedSite({
      website: { ...WEBSITE, status: 'FAILED', updatedAt: '2026-06-12T09:55:00Z' },
      deployments: [failedLatest, LIVE_DEPLOYMENT, { ...FAILED_DEPLOYMENT, active: false }],
      status: {
        websiteId: 3,
        status: 'FAILED',
        activeVersion: 2,
        live: true,
        latestDeployment: failedLatest,
      },
    });
    renderDetails();

    expect(await screen.findByText('Latest deployment failed')).toBeInTheDocument();
    expect(screen.getAllByText(/Archive contains an executable file\./).length).toBeGreaterThan(0);
    expect(
      screen.getByText(/previously published release \(version 2\) is still live/i),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /open site/i })).toHaveAttribute('href', LIVE_URL);
    expect(screen.getByText('Version 3')).toBeInTheDocument();
  });

  it('polls an in-progress deployment and stops once it is published', async () => {
    const deploying = {
      ...LIVE_DEPLOYMENT,
      id: 14,
      deploymentVersion: 3,
      status: 'DEPLOYING',
      uploadedAt: '2026-06-12T09:55:00Z',
      deployedAt: null,
      fileCount: null,
      totalSize: null,
      active: false,
    };
    websiteService.getWebsite
      .mockResolvedValueOnce({ ...WEBSITE, status: 'DEPLOYING' })
      .mockResolvedValue({ ...WEBSITE, status: 'PUBLISHED', updatedAt: '2026-06-12T10:00:00Z' });
    websiteService.listDeployments
      .mockResolvedValueOnce([deploying])
      .mockResolvedValue([{ ...deploying, status: 'PUBLISHED', active: true }]);
    websiteService.getStatus
      .mockResolvedValueOnce({
        websiteId: 3,
        status: 'DEPLOYING',
        activeVersion: null,
        live: false,
        latestDeployment: deploying,
      })
      .mockResolvedValue({
        websiteId: 3,
        status: 'PUBLISHED',
        activeVersion: 3,
        live: true,
        latestDeployment: { ...deploying, status: 'PUBLISHED', active: true },
      });

    renderDetails();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Portfolio' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Not published yet')).toBeInTheDocument();
    expect(
      screen.getByText(/This URL will start serving your website once a release is published/),
    ).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /open site/i })).not.toBeInTheDocument();

    await waitFor(() =>
      expect(screen.getByRole('link', { name: /open site/i })).toBeInTheDocument(),
    );
    expect(screen.queryByText('Not published yet')).not.toBeInTheDocument();
    expect(screen.getAllByText('Version 3').length).toBeGreaterThan(0);
    expect(websiteService.getStatus).toHaveBeenCalledTimes(2);

    // Polling stops after the terminal status, so no further requests are made.
    await act(async () => {
      await new Promise((resolve) => {
        setTimeout(resolve, 40);
      });
    });
    expect(websiteService.getStatus).toHaveBeenCalledTimes(2);
  });

  it('edits website metadata and updates the page', async () => {
    mockLoadedSite();
    websiteService.updateWebsite.mockResolvedValue({
      ...WEBSITE,
      projectName: 'Ada Portfolio',
      projectSlug: 'ada-portfolio',
      description: 'Updated description',
      url: '/sites/ada/ada-portfolio/',
    });
    const user = userEvent.setup();
    renderDetails();
    await screen.findByRole('heading', { level: 1, name: 'Portfolio' });

    await user.click(screen.getByRole('button', { name: 'Edit' }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByRole('heading', { name: 'Edit website' })).toBeInTheDocument();
    const nameInput = within(dialog).getByLabelText(/^Project name/i, inputOption);
    const slugInput = within(dialog).getByLabelText(/^Project slug/i, inputOption);
    const descriptionInput = within(dialog).getByLabelText(/^Description/i, {
      selector: 'textarea',
    });
    expect(nameInput).toHaveValue('Portfolio');
    expect(slugInput).toHaveValue('portfolio');
    expect(descriptionInput).toHaveValue('My personal site');
    expect(within(dialog).getByText('16/500 characters')).toBeInTheDocument();

    await user.clear(nameInput);
    await user.type(nameInput, 'Ada Portfolio');
    await user.clear(slugInput);
    await user.type(slugInput, 'ada-portfolio');
    await user.clear(descriptionInput);
    await user.type(descriptionInput, 'Updated description');
    expect(within(dialog).getByText('19/500 characters')).toBeInTheDocument();

    await user.click(within(dialog).getByRole('button', { name: 'Save changes' }));

    await waitFor(() =>
      expect(websiteService.updateWebsite).toHaveBeenCalledWith('3', {
        projectName: 'Ada Portfolio',
        projectSlug: 'ada-portfolio',
        description: 'Updated description',
      }),
    );
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(
      screen.getByRole('heading', { level: 1, name: 'Ada Portfolio' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Website details updated.')).toBeInTheDocument();
    expect(screen.getByText('http://localhost:8080/sites/ada/ada-portfolio/')).toBeInTheDocument();
  });

  it('maps a slug conflict and general errors onto the edit dialog', async () => {
    mockLoadedSite();
    websiteService.updateWebsite.mockRejectedValueOnce(
      apiError(409, 'SLUG_TAKEN', 'That slug is already in use.', {
        data: { fieldErrors: { projectSlug: 'That slug is already in use.' } },
      }),
    );
    const user = userEvent.setup();
    renderDetails();
    await screen.findByRole('heading', { level: 1, name: 'Portfolio' });

    await user.click(screen.getByRole('button', { name: 'Edit' }));
    const dialog = await screen.findByRole('dialog');
    const slugInput = within(dialog).getByLabelText(/^Project slug/i, inputOption);
    await user.clear(slugInput);
    await user.type(slugInput, 'taken-slug');
    await user.click(within(dialog).getByRole('button', { name: 'Save changes' }));

    expect(await within(dialog).findByText('That slug is already in use.')).toBeInTheDocument();
    expect(slugInput).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByRole('dialog')).toBeInTheDocument();

    websiteService.updateWebsite.mockRejectedValueOnce(
      apiError(500, 'INTERNAL_ERROR', 'Something went wrong on the server.'),
    );
    await user.click(within(dialog).getByRole('button', { name: 'Save changes' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(
      'Something went wrong on the server.',
    );
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('deletes the website after confirmation and returns to the list', async () => {
    mockLoadedSite();
    websiteService.deleteWebsite.mockResolvedValue(undefined);
    const user = userEvent.setup();
    renderDetails();
    await screen.findByRole('heading', { level: 1, name: 'Portfolio' });

    await user.click(screen.getByRole('button', { name: 'Delete' }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByRole('heading', { name: 'Delete website' })).toBeInTheDocument();
    expect(
      within(dialog).getByText(/permanently removes the hosted website, all 2 deployments/i),
    ).toBeInTheDocument();
    expect(websiteService.deleteWebsite).not.toHaveBeenCalled();

    await user.click(within(dialog).getByRole('button', { name: 'Delete website' }));

    await waitFor(() => expect(websiteService.deleteWebsite).toHaveBeenCalledWith('3'));
    expect(await screen.findByText('Websites list marker')).toBeInTheDocument();
    expect(screen.getByText('"Portfolio" was deleted.')).toBeInTheDocument();
  });

  it('keeps the website when deletion is cancelled or fails', async () => {
    mockLoadedSite();
    websiteService.deleteWebsite.mockRejectedValue(
      apiError(500, 'INTERNAL_ERROR', 'Something went wrong on the server.'),
    );
    const user = userEvent.setup();
    renderDetails();
    await screen.findByRole('heading', { level: 1, name: 'Portfolio' });

    await user.click(screen.getByRole('button', { name: 'Delete' }));
    let dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Keep website' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(websiteService.deleteWebsite).not.toHaveBeenCalled();
    expect(screen.getByRole('heading', { level: 1, name: 'Portfolio' })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Delete' }));
    dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Delete website' }));

    expect(
      await screen.findByText('Something went wrong on the server.'),
    ).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.getByRole('heading', { level: 1, name: 'Portfolio' })).toBeInTheDocument();
  });

  it('shows a not-found state for unknown websites', async () => {
    const notFound = apiError(404, 'NOT_FOUND', 'Website not found.');
    websiteService.getWebsite.mockRejectedValue(notFound);
    websiteService.listDeployments.mockRejectedValue(notFound);
    websiteService.getStatus.mockRejectedValue(notFound);
    renderDetails(999);

    expect(await screen.findByText('Website not found')).toBeInTheDocument();
    expect(
      screen.getByText(/may have been deleted, or it belongs to another account/i),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /back to my websites/i })).toHaveAttribute(
      'href',
      '/websites',
    );
  });

  it('retries after a load error', async () => {
    websiteService.getWebsite
      .mockRejectedValueOnce(apiError(500, 'INTERNAL_ERROR', 'Something went wrong on the server.'))
      .mockResolvedValue(WEBSITE);
    websiteService.listDeployments.mockResolvedValue([LIVE_DEPLOYMENT]);
    websiteService.getStatus.mockResolvedValue(STATUS);
    const user = userEvent.setup();
    renderDetails();

    expect(
      await screen.findByText("We couldn't load this website"),
    ).toBeInTheDocument();
    expect(screen.getByText('Something went wrong on the server.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /try again/i }));

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Portfolio' }),
    ).toBeInTheDocument();
    expect(screen.getByText(LIVE_URL)).toBeInTheDocument();
  });
});
