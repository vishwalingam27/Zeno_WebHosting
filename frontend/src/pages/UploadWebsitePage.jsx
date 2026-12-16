import { useEffect, useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Link, useSearchParams } from 'react-router-dom';
import {
  AlertCircle,
  Check,
  CheckCircle2,
  Copy,
  ExternalLink,
  Globe,
  Loader2,
  RotateCcw,
  UploadCloud,
} from 'lucide-react';
import { FileDropzone } from '../components/common/FileDropzone';
import { PageHeader } from '../components/common/PageHeader';
import { Alert } from '../components/ui/Alert';
import { Button, ButtonLink } from '../components/ui/Button';
import { Card } from '../components/ui/Card';
import { EmptyState } from '../components/ui/EmptyState';
import { Spinner } from '../components/ui/Spinner';
import { StatusBadge } from '../components/ui/StatusBadge';
import { TextField } from '../components/ui/TextField';
import { Textarea } from '../components/ui/Textarea';
import { useAuth } from '../hooks/useAuth';
import { useCopyToClipboard } from '../hooks/useCopyToClipboard';
import { usePolling } from '../hooks/usePolling';
import { useToast } from '../hooks/useToast';
import { getApiError } from '../services/api';
import { websiteService } from '../services/websiteService';
import {
  DEPLOYMENT_STATUS,
  LIMITS,
  PIPELINE_STEPS,
  ROUTES,
  STATUS_META,
  STATUS_POLL_INTERVAL_MS,
  isInProgressStatus,
  isTerminalStatus,
} from '../utils/constants';
import { hostedUrl, slugify } from '../utils/format';
import {
  validateDescription,
  validateProjectName,
  validateProjectSlug,
} from '../utils/validators';

const MAX_DESCRIPTION = 500;
const FORM_FIELDS = ['projectName', 'projectSlug', 'description'];
const ARCHIVE_REQUIREMENTS = [
  `A ZIP archive up to ${LIMITS.maxUploadLabel}`,
  'index.html at the top level of the archive (or a single top-level folder containing it)',
  `At most ${LIMITS.maxFileCount} files and ${LIMITS.maxExtractedLabel} extracted in total`,
  'Static assets only — HTML, CSS, JavaScript, images, fonts, JSON and similar',
  'No nested archives, executables, symlinks or path traversal entries',
];

const PRIMARY_ANCHOR =
  'inline-flex h-11 items-center justify-center gap-2 rounded-lg bg-zeno-accent px-5 text-sm font-medium text-black transition-colors hover:bg-zeno-accent-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-zeno-accent/40';

/**
 * Upload page. Creates a new website from a ZIP archive plus metadata, or —
 * when `?websiteId=<id>` is present — deploys a new version of an existing
 * website. After the archive is accepted the page polls the real deployment
 * status endpoint and renders each pipeline stage, the published result or
 * the backend's failure reason.
 */
export default function UploadWebsitePage() {
  const { user } = useAuth();
  const toast = useToast();
  const [searchParams] = useSearchParams();
  const websiteIdParam = searchParams.get('websiteId');
  const isRedeploy = Boolean(websiteIdParam);
  const { copied, copy } = useCopyToClipboard();

  const [phase, setPhase] = useState('form');
  const [file, setFile] = useState(null);
  const [fileError, setFileError] = useState(null);
  const [uploadError, setUploadError] = useState(null);
  const [progress, setProgress] = useState(0);
  const [uploadResult, setUploadResult] = useState(null);
  const [statusData, setStatusData] = useState(null);
  const [pollError, setPollError] = useState(null);

  const [target, setTarget] = useState(null);
  const [targetLoading, setTargetLoading] = useState(isRedeploy);
  const [targetError, setTargetError] = useState(null);
  const [targetReloadKey, setTargetReloadKey] = useState(0);

  const {
    register,
    handleSubmit,
    reset,
    control,
    setError,
    formState: { errors },
  } = useForm({
    defaultValues: { projectName: '', projectSlug: '', description: '' },
  });

  const projectNameValue = useWatch({ control, name: 'projectName' });
  const projectSlugValue = useWatch({ control, name: 'projectSlug' });
  const descriptionValue = useWatch({ control, name: 'description' }) || '';

  // Load the target website when redeploying.
  useEffect(() => {
    if (!isRedeploy) return undefined;
    let cancelled = false;
    websiteService
      .getWebsite(websiteIdParam)
      .then((site) => {
        if (cancelled) return;
        setTarget(site);
        setTargetLoading(false);
        setTargetError(null);
      })
      .catch((err) => {
        if (cancelled) return;
        setTargetError(getApiError(err));
        setTargetLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [isRedeploy, websiteIdParam, targetReloadKey]);

  const retryTarget = () => {
    setTargetLoading(true);
    setTargetError(null);
    setTargetReloadKey((value) => value + 1);
  };

  // Poll the real deployment status while the pipeline is running.
  usePolling(
    async () => {
      if (!uploadResult) return false;
      try {
        const status = await websiteService.getStatus(uploadResult.websiteId);
        setStatusData(status);
        if (isTerminalStatus(status.status)) {
          setPhase(status.status === DEPLOYMENT_STATUS.PUBLISHED ? 'published' : 'failed');
          return false;
        }
        return true;
      } catch (err) {
        setPollError(getApiError(err).message);
        setPhase('failed');
        return false;
      }
    },
    { enabled: phase === 'processing' && Boolean(uploadResult), intervalMs: STATUS_POLL_INTERVAL_MS },
  );

  const startUpload = async (payload) => {
    setUploadError(null);
    setPollError(null);
    setFileError(null);
    setProgress(0);
    setUploadResult(null);
    setStatusData(null);
    setPhase('uploading');
    try {
      const result = await websiteService.uploadWebsite(payload, {
        onUploadProgress: (event) => {
          if (event.total) {
            setProgress(Math.min(100, Math.round((event.loaded * 100) / event.total)));
          }
        },
      });
      setProgress(100);
      setUploadResult(result);
      setStatusData({
        websiteId: result.websiteId,
        status: result.status,
        activeVersion: null,
        live: false,
        latestDeployment: null,
      });
      if (isTerminalStatus(result.status)) {
        setPhase(result.status === DEPLOYMENT_STATUS.PUBLISHED ? 'published' : 'failed');
      } else {
        setPhase('processing');
      }
    } catch (error) {
      const apiError = getApiError(error);
      let mappedFields = 0;
      if (apiError.fieldErrors) {
        if (!isRedeploy) {
          FORM_FIELDS.forEach((field) => {
            if (apiError.fieldErrors[field]) {
              mappedFields += 1;
              setError(field, { type: 'server', message: apiError.fieldErrors[field] });
            }
          });
        }
        if (apiError.fieldErrors.file) {
          mappedFields += 1;
          setFileError(apiError.fieldErrors.file);
        }
      }
      if (mappedFields === 0) {
        let message = apiError.message;
        if (apiError.status === 429 && apiError.retryAfter != null) {
          message = `${message} Try again in ${apiError.retryAfter} seconds.`;
        }
        setUploadError({ ...apiError, message });
      }
      setPhase('form');
    }
  };

  const onSubmit = (values) => {
    if (!file) {
      setFileError('Choose a ZIP file to upload.');
      return;
    }
    setFileError(null);
    const payload = isRedeploy
      ? { file, websiteId: websiteIdParam }
      : {
          file,
          projectName: values.projectName.trim(),
          projectSlug: values.projectSlug.trim().toLowerCase(),
          description: values.description.trim(),
        };
    startUpload(payload);
  };

  const handleReset = () => {
    reset({ projectName: '', projectSlug: '', description: '' });
    setFile(null);
    setFileError(null);
    setUploadError(null);
    setPollError(null);
    setProgress(0);
    setUploadResult(null);
    setStatusData(null);
    setPhase('form');
    if (isRedeploy) setTargetReloadKey((value) => value + 1);
  };

  const handleCopy = async (url) => {
    const succeeded = await copy(url);
    if (succeeded) {
      toast.success('Website URL copied to the clipboard.');
    } else {
      toast.error('Could not copy the URL. Please copy it manually.');
    }
  };

  const title = isRedeploy ? 'Deploy a new version' : 'Upload a website';
  const description = isRedeploy
    ? 'Upload a new ZIP archive for this website. Each upload becomes a new immutable release.'
    : 'Package your static files as a ZIP archive and publish them to a hosted URL.';

  const previewSlug =
    projectSlugValue && projectSlugValue.trim()
      ? projectSlugValue.trim().toLowerCase()
      : projectNameValue && projectNameValue.trim().length >= 2
        ? slugify(projectNameValue)
        : null;
  const previewUrl =
    previewSlug && user?.username ? `/sites/${user.username}/${previewSlug}/` : null;

  const currentStatus = statusData?.status || DEPLOYMENT_STATUS.UPLOADING;
  const currentIndex = PIPELINE_STEPS.indexOf(currentStatus);
  const liveUrl = uploadResult ? hostedUrl(uploadResult.url) : '';
  const failureMessage =
    pollError ||
    statusData?.latestDeployment?.errorMessage ||
    'The deployment could not be completed. Please try again.';

  let body;

  if (isRedeploy && targetLoading) {
    body = (
      <Card className="flex items-center justify-center gap-3 p-10 text-sm text-zeno-muted">
        <Spinner className="text-blue-600" />
        Loading website…
      </Card>
    );
  } else if (isRedeploy && targetError) {
    body =
      targetError.status === 404 ? (
        <EmptyState
          icon={AlertCircle}
          title="Website not found"
          description="This website does not exist or does not belong to your account."
          action={
            <ButtonLink to={ROUTES.websites} variant="secondary">
              Back to my websites
            </ButtonLink>
          }
        />
      ) : (
        <Alert variant="error" title="We couldn't load this website">
          <p>{targetError.message}</p>
          <div className="mt-3">
            <Button size="sm" variant="secondary" icon={RotateCcw} onClick={retryTarget}>
              Try again
            </Button>
          </div>
        </Alert>
      );
  } else if (phase === 'form') {
    const redeployInProgress = isRedeploy && isInProgressStatus(target?.status);
    body = (
      <div className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_20rem]">
        <Card className="p-5 sm:p-6">
          <form onSubmit={handleSubmit(onSubmit)} noValidate className="space-y-5">
            {uploadError ? (
              <Alert variant="error" title="Upload failed">
                {uploadError.message}
              </Alert>
            ) : null}

            {isRedeploy && target ? (
              <div className="rounded-xl border border-zeno-border bg-slate-50/70 p-4">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <p className="text-xs font-medium uppercase tracking-wider text-slate-400">
                      Deploying to
                    </p>
                    <p className="mt-0.5 truncate text-sm font-semibold text-zeno-ink">
                      {target.projectName}
                    </p>
                    <p className="truncate font-mono text-xs text-slate-500">{target.url}</p>
                  </div>
                  <StatusBadge status={target.status} />
                </div>
                {redeployInProgress ? (
                  <Alert variant="warning" className="mt-3">
                    A deployment for this website is already in progress. Wait for it to finish
                    before uploading a new version.
                  </Alert>
                ) : null}
              </div>
            ) : null}

            <div>
              <p className="mb-1.5 text-sm font-medium text-zeno-ink">
                Website archive <span className="text-red-500" aria-hidden="true">*</span>
              </p>
              <FileDropzone
                file={file}
                onFileSelect={(selected) => {
                  setFile(selected);
                  setFileError(null);
                }}
                error={fileError}
              />
            </div>

            {!isRedeploy ? (
              <div className="space-y-4">
                <div className="grid gap-4 sm:grid-cols-2">
                  <TextField
                    label="Project name"
                    id="upload-project-name"
                    type="text"
                    placeholder="My portfolio"
                    maxLength={80}
                    required
                    error={errors.projectName?.message}
                    {...register('projectName', { validate: validateProjectName })}
                  />
                  <TextField
                    label="Project slug"
                    id="upload-project-slug"
                    type="text"
                    placeholder="my-portfolio"
                    maxLength={60}
                    hint="Optional. Leave blank to generate one from the project name."
                    error={errors.projectSlug?.message}
                    {...register('projectSlug', {
                      validate: (value) => validateProjectSlug(value, { optional: true }),
                    })}
                  />
                </div>
                {previewUrl ? (
                  <p className="-mt-1 text-xs text-zeno-muted">
                    Hosted at{' '}
                    <span className="break-all font-mono text-slate-600">{previewUrl}</span>
                  </p>
                ) : null}
                <Textarea
                  label="Description"
                  id="upload-description"
                  rows={3}
                  placeholder="A short description of this website (optional)."
                  hint={`${descriptionValue.length}/${MAX_DESCRIPTION} characters`}
                  error={errors.description?.message}
                  {...register('description', { validate: validateDescription })}
                />
              </div>
            ) : null}

            <div className="flex flex-col-reverse gap-2 border-t border-zeno-border pt-5 sm:flex-row sm:items-center sm:justify-end">
              {isRedeploy ? (
                <ButtonLink to={ROUTES.websiteDetails(websiteIdParam)} variant="secondary">
                  Cancel
                </ButtonLink>
              ) : null}
              <Button
                type="submit"
                size="lg"
                icon={UploadCloud}
                disabled={redeployInProgress}
              >
                {isRedeploy ? 'Upload and deploy' : 'Upload and publish'}
              </Button>
            </div>
          </form>
        </Card>

        <aside className="space-y-5">
          <Card className="p-5">
            <h2 className="text-sm font-semibold text-zeno-ink">Archive requirements</h2>
            <ul className="mt-3 space-y-2.5">
              {ARCHIVE_REQUIREMENTS.map((item) => (
                <li key={item} className="flex items-start gap-2 text-sm leading-5 text-slate-600">
                  <span className="mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center rounded-full bg-blue-50 text-blue-600">
                    <Check aria-hidden="true" className="h-3 w-3" />
                  </span>
                  <span>{item}</span>
                </li>
              ))}
            </ul>
          </Card>
          <Card className="border-blue-100 bg-blue-50/50 p-5">
            <h2 className="text-sm font-semibold text-blue-900">How deployments work</h2>
            <p className="mt-1.5 text-xs leading-5 text-blue-900/80">
              Every upload is validated before anything is extracted, then published as its own
              versioned release. If a re-deploy fails, the previously published release stays
              live.
            </p>
          </Card>
        </aside>
      </div>
    );
  } else if (phase === 'uploading') {
    body = (
      <Card className="mx-auto w-full max-w-xl p-6 sm:p-8">
        <div className="flex items-center gap-3">
          <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-blue-50 text-blue-600">
            <UploadCloud aria-hidden="true" className="h-5 w-5" />
          </span>
          <div className="min-w-0">
            <h2 className="text-base font-semibold text-zeno-ink">Uploading your archive</h2>
            <p className="truncate text-sm text-zeno-muted">{file?.name}</p>
          </div>
        </div>
        <div className="mt-6">
          <div className="flex items-center justify-between text-xs font-medium text-slate-600">
            <span>Uploading…</span>
            <span>{progress}%</span>
          </div>
          <div
            role="progressbar"
            aria-label="Upload progress"
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={progress}
            className="mt-2 h-2 overflow-hidden rounded-full bg-slate-100"
          >
            <div
              className="h-full rounded-full bg-blue-600 transition-[width] duration-200"
              style={{ width: `${progress}%` }}
            />
          </div>
        </div>
        <p className="mt-4 text-xs text-zeno-muted">
          Keep this tab open while the archive finishes uploading.
        </p>
      </Card>
    );
  } else if (phase === 'processing') {
    body = (
      <Card className="mx-auto w-full max-w-xl p-6 sm:p-8">
        <div className="flex items-center gap-3">
          <Spinner size="md" className="text-blue-600" />
          <div>
            <h2 className="text-base font-semibold text-zeno-ink">Processing deployment</h2>
            <p className="text-sm text-zeno-muted">
              Version {uploadResult?.deploymentVersion} is being prepared for publishing.
            </p>
          </div>
        </div>
        <ol className="mt-6 space-y-4" aria-label="Deployment pipeline">
          {PIPELINE_STEPS.map((step, index) => {
            const meta = STATUS_META[step];
            const state = index < currentIndex ? 'done' : index === currentIndex ? 'active' : 'pending';
            return (
              <li
                key={step}
                aria-current={state === 'active' ? 'step' : undefined}
                className="flex items-start gap-3"
              >
                <span className="mt-0.5 flex h-6 w-6 shrink-0 items-center justify-center">
                  {state === 'done' ? (
                    <CheckCircle2 aria-hidden="true" className="h-5 w-5 text-emerald-600" />
                  ) : state === 'active' ? (
                    <Loader2 aria-hidden="true" className="h-5 w-5 animate-spin text-blue-600" />
                  ) : (
                    <span
                      aria-hidden="true"
                      className="flex h-5 w-5 items-center justify-center rounded-full border-2 border-slate-200 text-[10px] font-semibold text-slate-400"
                    >
                      {index + 1}
                    </span>
                  )}
                </span>
                <div className="min-w-0 flex-1">
                  <p
                    className={`text-sm font-medium ${
                      state === 'pending' ? 'text-slate-400' : 'text-zeno-ink'
                    }`}
                  >
                    {meta.label}
                    <span className="sr-only">
                      {state === 'done' ? ' — completed' : state === 'active' ? ' — in progress' : ' — pending'}
                    </span>
                  </p>
                  <p
                    className={`mt-0.5 text-xs leading-5 ${
                      state === 'pending' ? 'text-slate-400' : 'text-zeno-muted'
                    }`}
                  >
                    {meta.description}
                  </p>
                </div>
              </li>
            );
          })}
        </ol>
        <p className="mt-6 rounded-lg border border-zeno-border bg-slate-50 px-3 py-2.5 text-xs leading-5 text-zeno-muted">
          This page updates automatically as the deployment progresses.
        </p>
      </Card>
    );
  } else if (phase === 'published') {
    body = (
      <Card className="mx-auto w-full max-w-xl p-6 text-center sm:p-8">
        <span className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-emerald-50 text-emerald-600">
          <CheckCircle2 aria-hidden="true" className="h-6 w-6" />
        </span>
        <h2 className="mt-4 text-lg font-semibold text-zeno-ink">Your website is live</h2>
        <p className="mt-1 text-sm text-zeno-muted">
          Version {uploadResult?.deploymentVersion} was published successfully.
        </p>

        <div className="mt-5 flex items-center gap-2 rounded-xl border border-zeno-border bg-slate-50 p-2 pl-3 text-left">
          <Globe aria-hidden="true" className="h-4 w-4 shrink-0 text-slate-400" />
          <span className="min-w-0 flex-1 truncate font-mono text-xs text-slate-700" title={liveUrl}>
            {liveUrl}
          </span>
          <Button
            variant="secondary"
            size="sm"
            icon={copied ? Check : Copy}
            onClick={() => handleCopy(liveUrl)}
          >
            {copied ? 'Copied' : 'Copy URL'}
          </Button>
        </div>

        <div className="mt-6 flex flex-col items-stretch justify-center gap-2 sm:flex-row sm:items-center">
          <a href={liveUrl} target="_blank" rel="noopener noreferrer" className={PRIMARY_ANCHOR}>
            Open website
            <ExternalLink aria-hidden="true" className="h-4 w-4" />
          </a>
          <ButtonLink to={ROUTES.websiteDetails(uploadResult.websiteId)} variant="secondary" size="lg">
            View website details
          </ButtonLink>
        </div>

        <button
          type="button"
          onClick={handleReset}
          className="mt-5 rounded text-sm font-medium text-blue-700 transition-colors hover:text-blue-800 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500"
        >
          {isRedeploy ? 'Deploy another version' : 'Upload another website'}
        </button>
      </Card>
    );
  } else {
    body = (
      <Card className="mx-auto w-full max-w-xl p-6 sm:p-8">
        <div className="flex items-center gap-3">
          <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-red-50 text-red-600">
            <AlertCircle aria-hidden="true" className="h-5 w-5" />
          </span>
          <div>
            <h2 className="text-base font-semibold text-zeno-ink">Deployment failed</h2>
            <p className="text-sm text-zeno-muted">
              Version {uploadResult?.deploymentVersion} could not be published.
            </p>
          </div>
        </div>

        <Alert variant="error" title="What went wrong" className="mt-5">
          {failureMessage}
        </Alert>

        <p className="mt-4 text-sm leading-6 text-slate-600">
          {isRedeploy
            ? 'Any previously published release of this website remains live and unchanged.'
            : 'Nothing was published. Fix the issue in your archive and try again.'}
        </p>

        <div className="mt-6 flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          {isRedeploy ? (
            <ButtonLink to={ROUTES.websiteDetails(uploadResult?.websiteId || websiteIdParam)} variant="secondary">
              Back to website details
            </ButtonLink>
          ) : (
            <ButtonLink to={ROUTES.websites} variant="secondary">
              Go to my websites
            </ButtonLink>
          )}
          <Button icon={RotateCcw} onClick={handleReset}>
            Try again
          </Button>
        </div>
      </Card>
    );
  }

  return (
    <div className="space-y-6">
      <PageHeader eyebrow="Deploy" title={title} description={description} />
      {body}
      {phase === 'form' && !isRedeploy ? (
        <p className="text-center text-xs text-zeno-muted">
          Looking for an existing website?{' '}
          <Link
            to={ROUTES.websites}
            className="font-medium text-blue-700 hover:text-blue-800 hover:underline"
          >
            Open it from My websites
          </Link>{' '}
          to deploy a new version.
        </p>
      ) : null}
    </div>
  );
}
