import { describe, expect, it, vi } from 'vitest';
import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import UploadWebsitePage from './UploadWebsitePage';
import { websiteService } from '../services/websiteService';
import { apiError, makeZipFile, renderWithProviders } from '../test/utils';

vi.mock('../utils/constants', async (importOriginal) => {
  const actual = await importOriginal();
  return { ...actual, STATUS_POLL_INTERVAL_MS: 5 };
});

vi.mock('../services/websiteService', () => ({
  websiteService: {
    uploadWebsite: vi.fn(),
    getStatus: vi.fn(),
    getWebsite: vi.fn(),
  },
}));

function renderUpload(route = '/upload') {
  return renderWithProviders(
    <Routes>
      <Route path="/upload" element={<UploadWebsitePage />} />
      <Route path="/websites" element={<p>Websites marker</p>} />
      <Route path="/websites/:id" element={<p>Website details marker</p>} />
    </Routes>,
    { route },
  );
}

const inputOption = { selector: 'input' };

function fileInput() {
  return document.querySelector('input[type="file"]');
}

const SITE = {
  id: 9,
  projectName: 'Portfolio',
  projectSlug: 'portfolio',
  description: 'My portfolio',
  status: 'PUBLISHED',
  url: '/sites/ada/portfolio/',
  entryFile: 'index.html',
  createdAt: '2026-01-10T10:00:00Z',
  updatedAt: '2026-06-10T10:00:00Z',
};

const UPLOAD_RESULT = {
  websiteId: 9,
  deploymentId: 4,
  deploymentVersion: 1,
  status: 'UPLOADING',
  url: '/sites/ada/my-portfolio/',
};

const statusPayload = (status, extra = {}) => ({
  websiteId: 9,
  status,
  activeVersion: null,
  live: false,
  latestDeployment: null,
  ...extra,
});

describe('UploadWebsitePage', () => {
  it('validates the form and selected archive locally', async () => {
    const user = userEvent.setup({ applyAccept: false });
    const { container } = renderUpload();

    expect(
      screen.getByRole('heading', { level: 1, name: 'Upload a website' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Archive requirements')).toBeInTheDocument();
    expect(screen.getByText(/A ZIP archive up to 10 MB/)).toBeInTheDocument();

    // Typing a project name derives a slug and previews the hosted URL.
    await user.type(screen.getByLabelText(/^Project name/i, inputOption), 'My Portfolio');
    expect(screen.getByText('/sites/ada/my-portfolio/')).toBeInTheDocument();

    // An explicit slug overrides the derived one.
    await user.type(screen.getByLabelText(/^Project slug/i, inputOption), 'custom-site');
    expect(screen.getByText('/sites/ada/custom-site/')).toBeInTheDocument();

    // Missing archive is reported after the metadata passes validation.
    await user.click(screen.getByRole('button', { name: /upload and publish/i }));
    expect(await screen.findByText('Choose a ZIP file to upload.')).toBeInTheDocument();
    expect(websiteService.uploadWebsite).not.toHaveBeenCalled();

    // Non-ZIP files are rejected by the dropzone.
    await user.upload(
      fileInput(),
      new File(['hello'], 'notes.txt', { type: 'text/plain' }),
    );
    expect(await screen.findByText('Only .zip archives are accepted.')).toBeInTheDocument();
    expect(container.querySelector('input[type="file"]')).toBeInTheDocument();

    // A valid ZIP is displayed with its size and can be removed again.
    await user.upload(fileInput(), makeZipFile('portfolio.zip', 2048));
    expect(await screen.findByText('portfolio.zip')).toBeInTheDocument();
    expect(screen.getByText('2 KB')).toBeInTheDocument();
    expect(screen.queryByText('Only .zip archives are accepted.')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /remove selected file/i }));
    expect(screen.queryByText('portfolio.zip')).not.toBeInTheDocument();
    expect(screen.getByText('Choose a ZIP file')).toBeInTheDocument();

    // Project name is still validated by react-hook-form.
    await user.clear(screen.getByLabelText(/^Project name/i, inputOption));
    await user.click(screen.getByRole('button', { name: /upload and publish/i }));
    expect(await screen.findByText('Project name is required.')).toBeInTheDocument();
  });

  it('uploads the archive, follows the pipeline and shows the published site', async () => {
    const user = userEvent.setup();
    let resolveUpload;
    let capturedPayload;
    websiteService.uploadWebsite.mockImplementation((payload, options) => {
      capturedPayload = payload;
      options?.onUploadProgress?.({ loaded: 512, total: 1024 });
      return new Promise((resolve) => {
        resolveUpload = resolve;
      });
    });
    let resolveFirstStatus;
    websiteService.getStatus
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            resolveFirstStatus = resolve;
          }),
      )
      .mockResolvedValueOnce(statusPayload('DEPLOYING'))
      .mockResolvedValueOnce(
        statusPayload('PUBLISHED', {
          activeVersion: 1,
          live: true,
          latestDeployment: { id: 4, deploymentVersion: 1, status: 'PUBLISHED', active: true },
        }),
      );

    renderUpload();
    const zip = makeZipFile('portfolio.zip', 4096);
    await user.upload(fileInput(), zip);
    await user.type(screen.getByLabelText(/^Project name/i, inputOption), 'My Portfolio');
    await user.type(
      screen.getByLabelText(/^Description/i, { selector: 'textarea' }),
      '  A personal site  ',
    );
    await user.click(screen.getByRole('button', { name: /upload and publish/i }));

    // Upload progress is displayed while the request is in flight.
    expect(
      await screen.findByRole('heading', { name: 'Uploading your archive' }),
    ).toBeInTheDocument();
    expect(screen.getByText('portfolio.zip')).toBeInTheDocument();
    const progressbar = screen.getByRole('progressbar', { name: /upload progress/i });
    expect(progressbar).toHaveAttribute('aria-valuenow', '50');
    expect(screen.getByText('50%')).toBeInTheDocument();

    expect(capturedPayload).toEqual({
      file: zip,
      projectName: 'My Portfolio',
      projectSlug: '',
      description: 'A personal site',
    });

    // Resolving the upload moves the page to the processing view.
    await act(async () => {
      resolveUpload(UPLOAD_RESULT);
    });
    expect(
      await screen.findByRole('heading', { name: 'Processing deployment' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Version 1 is being prepared for publishing.')).toBeInTheDocument();

    const pipeline = screen.getByRole('list', { name: /deployment pipeline/i });
    const steps = within(pipeline).getAllByRole('listitem');
    expect(steps).toHaveLength(5);
    expect(steps[0]).toHaveAttribute('aria-current', 'step');
    expect(steps[0]).toHaveTextContent('Uploading');

    await waitFor(() => expect(websiteService.getStatus).toHaveBeenCalledTimes(1));
    await act(async () => {
      resolveFirstStatus(statusPayload('VALIDATING'));
    });
    await waitFor(() =>
      expect(within(pipeline).getAllByRole('listitem')[1]).toHaveAttribute('aria-current', 'step'),
    );

    // Polling continues until the deployment is published.
    expect(
      await screen.findByRole('heading', { level: 2, name: 'Your website is live' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Version 1 was published successfully.')).toBeInTheDocument();
    expect(websiteService.getStatus).toHaveBeenCalledWith(9);
    expect(websiteService.getStatus).toHaveBeenCalledTimes(3);

    const liveUrl = 'http://localhost:8080/sites/ada/my-portfolio/';
    const openLink = screen.getByRole('link', { name: /open website/i });
    expect(openLink).toHaveAttribute('href', liveUrl);
    expect(openLink).toHaveAttribute('target', '_blank');
    expect(openLink).toHaveAttribute('rel', 'noopener noreferrer');
    expect(screen.getByRole('link', { name: /view website details/i })).toHaveAttribute(
      'href',
      '/websites/9',
    );

    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    await user.click(screen.getByRole('button', { name: /copy url/i }));
    expect(writeText).toHaveBeenCalledWith(liveUrl);
    expect(await screen.findByRole('button', { name: /copied/i })).toBeInTheDocument();
    expect(screen.getByText('Website URL copied to the clipboard.')).toBeInTheDocument();

    // The user can start over with a fresh form.
    await user.click(screen.getByRole('button', { name: /upload another website/i }));
    expect(screen.getByRole('button', { name: /upload and publish/i })).toBeInTheDocument();
    expect(screen.getByLabelText(/^Project name/i, inputOption)).toHaveValue('');
    expect(screen.getByText('Choose a ZIP file')).toBeInTheDocument();
  });

  it('maps server-side field errors and rate limits back onto the form', async () => {
    const user = userEvent.setup();
    websiteService.uploadWebsite.mockRejectedValueOnce(
      apiError(409, 'SLUG_TAKEN', 'That slug is already in use.', {
        data: { fieldErrors: { projectSlug: 'That slug is already in use.' } },
      }),
    );

    renderUpload();
    await user.upload(fileInput(), makeZipFile('portfolio.zip'));
    await user.type(screen.getByLabelText(/^Project name/i, inputOption), 'My Portfolio');
    await user.type(screen.getByLabelText(/^Project slug/i, inputOption), 'taken-slug');
    await user.click(screen.getByRole('button', { name: /upload and publish/i }));

    expect(await screen.findByText('That slug is already in use.')).toBeInTheDocument();
    expect(screen.getByLabelText(/^Project slug/i, inputOption)).toHaveAttribute(
      'aria-invalid',
      'true',
    );
    expect(screen.getByRole('button', { name: /upload and publish/i })).toBeInTheDocument();

    websiteService.uploadWebsite.mockRejectedValueOnce(
      apiError(429, 'RATE_LIMIT_EXCEEDED', 'Too many requests. Please wait a moment and try again.', {
        headers: { 'retry-after': '42' },
      }),
    );
    await user.click(screen.getByRole('button', { name: /upload and publish/i }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Upload failed');
    expect(alert).toHaveTextContent('Try again in 42 seconds.');
  });

  it('shows the deployment failure reason and lets the user try again', async () => {
    const user = userEvent.setup();
    websiteService.uploadWebsite.mockResolvedValue(UPLOAD_RESULT);
    websiteService.getStatus.mockResolvedValue(
      statusPayload('FAILED', {
        latestDeployment: {
          id: 4,
          deploymentVersion: 1,
          status: 'FAILED',
          errorMessage: 'The archive does not contain an index.html file at its root.',
          active: false,
        },
      }),
    );

    renderUpload();
    await user.upload(fileInput(), makeZipFile('portfolio.zip'));
    await user.type(screen.getByLabelText(/^Project name/i, inputOption), 'My Portfolio');
    await user.click(screen.getByRole('button', { name: /upload and publish/i }));

    expect(
      await screen.findByRole('heading', { name: 'Deployment failed' }),
    ).toBeInTheDocument();
    expect(
      screen.getByText('The archive does not contain an index.html file at its root.'),
    ).toBeInTheDocument();
    expect(
      screen.getByText('Nothing was published. Fix the issue in your archive and try again.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /go to my websites/i })).toHaveAttribute(
      'href',
      '/websites',
    );

    await user.click(screen.getByRole('button', { name: /try again/i }));
    expect(screen.getByLabelText(/^Project name/i, inputOption)).toHaveValue('');
    expect(screen.getByText('Choose a ZIP file')).toBeInTheDocument();
  });

  it('reports a polling error as a failed deployment', async () => {
    const user = userEvent.setup();
    websiteService.uploadWebsite.mockResolvedValue(UPLOAD_RESULT);
    websiteService.getStatus.mockRejectedValue(
      apiError(404, 'NOT_FOUND', 'Website not found.'),
    );

    renderUpload();
    await user.upload(fileInput(), makeZipFile('portfolio.zip'));
    await user.type(screen.getByLabelText(/^Project name/i, inputOption), 'My Portfolio');
    await user.click(screen.getByRole('button', { name: /upload and publish/i }));

    expect(await screen.findByRole('heading', { name: 'Deployment failed' })).toBeInTheDocument();
    expect(screen.getByText('Website not found.')).toBeInTheDocument();
  });

  it('redeploys an existing website through the websiteId query parameter', async () => {
    const user = userEvent.setup();
    websiteService.getWebsite.mockResolvedValue(SITE);
    const zip = makeZipFile('portfolio-v2.zip');
    websiteService.uploadWebsite.mockResolvedValue({
      websiteId: 9,
      deploymentId: 5,
      deploymentVersion: 2,
      status: 'UPLOADING',
      url: '/sites/ada/portfolio/',
    });
    websiteService.getStatus.mockResolvedValue(
      statusPayload('PUBLISHED', { activeVersion: 2, live: true }),
    );

    renderUpload('/upload?websiteId=9');

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Deploy a new version' }),
    ).toBeInTheDocument();
    expect(await screen.findByText('Deploying to')).toBeInTheDocument();
    expect(websiteService.getWebsite).toHaveBeenCalledWith('9');
    expect(screen.getAllByText('Portfolio').length).toBeGreaterThan(0);
    expect(screen.getByText('/sites/ada/portfolio/')).toBeInTheDocument();
    expect(screen.queryByLabelText(/^Project name/i, inputOption)).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Cancel' })).toHaveAttribute('href', '/websites/9');

    await user.upload(fileInput(), zip);
    await user.click(screen.getByRole('button', { name: /upload and deploy/i }));

    expect(
      await screen.findByRole('heading', { level: 2, name: 'Your website is live' }),
    ).toBeInTheDocument();
    expect(websiteService.uploadWebsite).toHaveBeenCalledWith(
      { file: zip, websiteId: '9' },
      expect.objectContaining({ onUploadProgress: expect.any(Function) }),
    );
    expect(screen.getByText('Version 2 was published successfully.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /view website details/i })).toHaveAttribute(
      'href',
      '/websites/9',
    );

    await user.click(screen.getByRole('button', { name: /deploy another version/i }));
    expect(screen.getByRole('button', { name: /upload and deploy/i })).toBeInTheDocument();
  });

  it('warns and disables the form when a redeploy target is still in progress', async () => {
    websiteService.getWebsite.mockResolvedValue({ ...SITE, status: 'DEPLOYING' });
    renderUpload('/upload?websiteId=9');

    expect(
      await screen.findByText(/A deployment for this website is already in progress/i),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /upload and deploy/i })).toBeDisabled();
  });

  it('explains when the redeploy target does not exist', async () => {
    websiteService.getWebsite.mockRejectedValue(apiError(404, 'NOT_FOUND', 'Website not found.'));
    renderUpload('/upload?websiteId=404');

    expect(await screen.findByText('Website not found')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /back to my websites/i })).toHaveAttribute(
      'href',
      '/websites',
    );
  });
});
