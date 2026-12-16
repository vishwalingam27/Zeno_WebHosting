import { describe, expect, it, vi } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import MyWebsitesPage from './MyWebsitesPage';
import { websiteService } from '../services/websiteService';
import { apiError, renderWithProviders } from '../test/utils';

vi.mock('../utils/constants', async (importOriginal) => {
  const actual = await importOriginal();
  return { ...actual, SEARCH_DEBOUNCE_MS: 5 };
});

vi.mock('../services/websiteService', () => ({
  websiteService: { listWebsites: vi.fn(), deleteWebsite: vi.fn() },
}));

const site = (overrides = {}) => ({
  id: 1,
  projectName: 'Portfolio',
  projectSlug: 'portfolio',
  description: 'My personal site',
  status: 'PUBLISHED',
  url: '/sites/ada/portfolio/',
  entryFile: 'index.html',
  createdAt: '2026-01-10T10:00:00Z',
  updatedAt: new Date(Date.now() - 60 * 60 * 1000).toISOString(),
  ...overrides,
});

const pageOf = (content, { page = 0, totalElements = content.length, totalPages = 1, size = 12 } = {}) => ({
  content,
  page,
  size,
  totalElements,
  totalPages,
  first: page === 0,
  last: page >= totalPages - 1,
});

describe('MyWebsitesPage', () => {
  it('renders websites with status, hosted link and actions', async () => {
    websiteService.listWebsites.mockResolvedValue(pageOf([site()]));
    renderWithProviders(<MyWebsitesPage />);

    expect(await screen.findByRole('heading', { level: 1, name: 'My websites' })).toBeInTheDocument();
    const row = (await screen.findByRole('link', { name: 'Portfolio' })).closest('li');
    expect(within(row).getByText('/sites/ada/portfolio/')).toBeInTheDocument();
    expect(within(row).getByText('Published')).toBeInTheDocument();
    expect(within(row).getByText('My personal site')).toBeInTheDocument();
    expect(screen.getByText('1 website found')).toBeInTheDocument();

    const open = screen.getByRole('link', { name: /open portfolio in a new tab/i });
    expect(open).toHaveAttribute('href', 'http://localhost:8080/sites/ada/portfolio/');
    expect(open).toHaveAttribute('target', '_blank');
    expect(open).toHaveAttribute('rel', 'noopener noreferrer');

    expect(screen.getByRole('link', { name: /view details for portfolio/i })).toHaveAttribute(
      'href',
      '/websites/1',
    );
    expect(websiteService.listWebsites).toHaveBeenCalledWith({
      page: 0,
      size: 12,
      search: '',
      status: 'ALL',
      sort: 'updatedAt,desc',
    });
  });

  it('shows the first-run empty state for accounts without websites', async () => {
    websiteService.listWebsites.mockResolvedValue(pageOf([]));
    renderWithProviders(<MyWebsitesPage />);

    expect(
      await screen.findByText("You haven't published a website yet"),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /upload your first website/i })).toHaveAttribute(
      'href',
      '/upload',
    );
  });

  it('sends the debounced search term to the API', async () => {
    websiteService.listWebsites.mockResolvedValue(pageOf([site()]));
    const user = userEvent.setup();
    renderWithProviders(<MyWebsitesPage />);
    await screen.findByText('Portfolio');

    await user.type(screen.getByLabelText(/search websites/i), 'port');

    await waitFor(() =>
      expect(websiteService.listWebsites).toHaveBeenLastCalledWith(
        expect.objectContaining({ search: 'port', page: 0 }),
      ),
    );
  });

  it('filters by status and clears filters when nothing matches', async () => {
    websiteService.listWebsites
      .mockResolvedValueOnce(pageOf([site()]))
      .mockResolvedValueOnce(pageOf([]))
      .mockResolvedValueOnce(pageOf([site()]));
    const user = userEvent.setup();
    renderWithProviders(<MyWebsitesPage />);
    await screen.findByText('Portfolio');

    await user.selectOptions(screen.getByLabelText(/filter by status/i), 'FAILED');

    expect(await screen.findByText('No websites match your filters')).toBeInTheDocument();
    expect(websiteService.listWebsites).toHaveBeenLastCalledWith(
      expect.objectContaining({ status: 'FAILED', page: 0 }),
    );

    const clearButtons = screen.getAllByRole('button', { name: /clear filters/i });
    await user.click(clearButtons[0]);

    expect(await screen.findByText('Portfolio')).toBeInTheDocument();
    expect(screen.getByLabelText(/filter by status/i)).toHaveValue('ALL');
    expect(websiteService.listWebsites).toHaveBeenLastCalledWith(
      expect.objectContaining({ status: 'ALL', page: 0 }),
    );
  });

  it('paginates through results', async () => {
    websiteService.listWebsites
      .mockResolvedValueOnce(
        pageOf([site()], { page: 0, totalElements: 13, totalPages: 2 }),
      )
      .mockResolvedValueOnce(
        pageOf([site({ id: 13, projectName: 'Last Site', projectSlug: 'last-site' })], {
          page: 1,
          totalElements: 13,
          totalPages: 2,
        }),
      );
    const user = userEvent.setup();
    renderWithProviders(<MyWebsitesPage />);
    await screen.findByText('Portfolio');

    expect(screen.getByText('Page 1 of 2')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /previous/i })).toBeDisabled();

    await user.click(screen.getByRole('button', { name: /next/i }));

    expect(await screen.findByText('Last Site')).toBeInTheDocument();
    expect(screen.getByText('Page 2 of 2')).toBeInTheDocument();
    expect(websiteService.listWebsites).toHaveBeenLastCalledWith(
      expect.objectContaining({ page: 1 }),
    );
  });

  it('deletes a website after confirmation and refreshes the list', async () => {
    websiteService.listWebsites
      .mockResolvedValueOnce(pageOf([site()]))
      .mockResolvedValueOnce(pageOf([]));
    websiteService.deleteWebsite.mockResolvedValue(undefined);
    const user = userEvent.setup();
    renderWithProviders(<MyWebsitesPage />);
    await screen.findByText('Portfolio');

    await user.click(screen.getByRole('button', { name: /delete portfolio/i }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/permanently removes the hosted website/i)).toBeInTheDocument();
    expect(websiteService.deleteWebsite).not.toHaveBeenCalled();

    await user.click(within(dialog).getByRole('button', { name: 'Delete website' }));

    await waitFor(() => expect(websiteService.deleteWebsite).toHaveBeenCalledWith(1));
    expect(await screen.findByText('Website deleted')).toBeInTheDocument();
    expect(await screen.findByText("You haven't published a website yet")).toBeInTheDocument();
  });

  it('keeps the website when the confirmation is cancelled', async () => {
    websiteService.listWebsites.mockResolvedValue(pageOf([site()]));
    const user = userEvent.setup();
    renderWithProviders(<MyWebsitesPage />);
    await screen.findByText('Portfolio');

    await user.click(screen.getByRole('button', { name: /delete portfolio/i }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Keep website' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(websiteService.deleteWebsite).not.toHaveBeenCalled();
  });

  it('shows an error alert and retries the request', async () => {
    websiteService.listWebsites
      .mockRejectedValueOnce(apiError(500, 'INTERNAL_ERROR', 'Something went wrong on the server.'))
      .mockResolvedValueOnce(pageOf([site()]));
    const user = userEvent.setup();
    renderWithProviders(<MyWebsitesPage />);

    expect(await screen.findByText("We couldn't load your websites")).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /try again/i }));

    expect(await screen.findByText('Portfolio')).toBeInTheDocument();
  });
});
