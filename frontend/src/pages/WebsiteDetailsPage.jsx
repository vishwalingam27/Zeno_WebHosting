import { useCallback, useEffect, useRef, useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Link, useNavigate, useParams } from 'react-router-dom';
import {
  AlertCircle,
  Check,
  Copy,
  ExternalLink,
  Pencil,
  RefreshCw,
  Rocket,
  Trash2,
  UploadCloud,
} from 'lucide-react';
import { DeploymentTimeline } from '../components/common/DeploymentTimeline';
import { PageHeader } from '../components/common/PageHeader';
import { Alert } from '../components/ui/Alert';
import { Button, ButtonLink } from '../components/ui/Button';
import { Card } from '../components/ui/Card';
import { ConfirmDialog } from '../components/ui/ConfirmDialog';
import { EmptyState } from '../components/ui/EmptyState';
import { Modal } from '../components/ui/Modal';
import { PageLoader } from '../components/ui/Spinner';
import { StatusBadge } from '../components/ui/StatusBadge';
import { TextField } from '../components/ui/TextField';
import { Textarea } from '../components/ui/Textarea';
import { useCopyToClipboard } from '../hooks/useCopyToClipboard';
import { usePolling } from '../hooks/usePolling';
import { useToast } from '../hooks/useToast';
import { getApiError } from '../services/api';
import { websiteService } from '../services/websiteService';
import {
  DETAILS_POLL_INTERVAL_MS,
  ROUTES,
  STATUS_META,
  isInProgressStatus,
} from '../utils/constants';
import { formatBytes, formatDateTime, formatRelativeTime, hostedUrl } from '../utils/format';
import {
  validateDescription,
  validateProjectName,
  validateProjectSlug,
} from '../utils/validators';

const EDIT_FIELDS = ['projectName', 'projectSlug', 'description'];

const SECONDARY_ANCHOR =
  'inline-flex h-10 items-center justify-center gap-2 rounded-lg border border-zeno-border bg-zeno-surface px-4 text-sm font-medium text-zeno-ink transition-colors hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500/40';

/**
 * Website details: live overview, hosted URL, editable metadata, deployment
 * history and destructive actions. Polls the status endpoints while a
 * deployment is in progress.
 */
export default function WebsiteDetailsPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const toast = useToast();
  const { copied, copy } = useCopyToClipboard();

  const [website, setWebsite] = useState(null);
  const [deployments, setDeployments] = useState([]);
  const [status, setStatus] = useState(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [refreshing, setRefreshing] = useState(false);

  const [editOpen, setEditOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [editError, setEditError] = useState(null);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [deleting, setDeleting] = useState(false);

  const mountedRef = useRef(true);
  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const fetchAll = useCallback(
    () =>
      Promise.all([
        websiteService.getWebsite(id),
        websiteService.listDeployments(id),
        websiteService.getStatus(id),
      ]),
    [id],
  );

  useEffect(() => {
    let cancelled = false;
    fetchAll()
      .then(([site, deps, st]) => {
        if (cancelled) return;
        setWebsite(site);
        setDeployments(deps);
        setStatus(st);
        setLoadError(null);
        setLoading(false);
      })
      .catch((err) => {
        if (cancelled) return;
        setLoadError(getApiError(err));
        setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [fetchAll, reloadKey]);

  const retryLoad = () => {
    setLoading(true);
    setLoadError(null);
    setReloadKey((value) => value + 1);
  };

  const inProgress = Boolean(
    (website && isInProgressStatus(website.status)) || isInProgressStatus(status?.status),
  );

  usePolling(
    async () => {
      try {
        const [site, deps, st] = await Promise.all([
          websiteService.getWebsite(id),
          websiteService.listDeployments(id),
          websiteService.getStatus(id),
        ]);
        if (!mountedRef.current) return false;
        setWebsite(site);
        setDeployments(deps);
        setStatus(st);
        return isInProgressStatus(st.status) || isInProgressStatus(site.status);
      } catch {
        return false;
      }
    },
    {
      enabled: inProgress && !loading && !loadError && !editOpen,
      intervalMs: DETAILS_POLL_INTERVAL_MS,
      immediate: false,
    },
  );

  const editForm = useForm({
    defaultValues: { projectName: '', projectSlug: '', description: '' },
  });
  const descriptionValue = useWatch({ control: editForm.control, name: 'description' }) || '';

  useEffect(() => {
    if (editOpen && website) {
      editForm.reset({
        projectName: website.projectName,
        projectSlug: website.projectSlug,
        description: website.description || '',
      });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [editOpen, website]);

  const handleRefresh = async () => {
    setRefreshing(true);
    try {
      const [site, deps, st] = await fetchAll();
      if (!mountedRef.current) return;
      setWebsite(site);
      setDeployments(deps);
      setStatus(st);
      setLoadError(null);
    } catch (err) {
      if (!mountedRef.current) return;
      toast.error(getApiError(err).message);
    } finally {
      if (mountedRef.current) setRefreshing(false);
    }
  };

  const handleCopy = async (url) => {
    const succeeded = await copy(url);
    if (succeeded) {
      toast.success('Website URL copied to the clipboard.');
    } else {
      toast.error('Could not copy the URL. Please copy it manually.');
    }
  };

  const submitEdit = editForm.handleSubmit(async (values) => {
    setSaving(true);
    setEditError(null);
    try {
      const updated = await websiteService.updateWebsite(id, {
        projectName: values.projectName.trim(),
        projectSlug: values.projectSlug.trim().toLowerCase(),
        description: values.description.trim(),
      });
      setWebsite(updated);
      toast.success('Website details updated.');
      setEditOpen(false);
    } catch (error) {
      const apiError = getApiError(error);
      let mapped = 0;
      if (apiError.fieldErrors) {
        EDIT_FIELDS.forEach((field) => {
          if (apiError.fieldErrors[field]) {
            mapped += 1;
            editForm.setError(field, { type: 'server', message: apiError.fieldErrors[field] });
          }
        });
      }
      if (mapped === 0) setEditError(apiError.message);
    } finally {
      if (mountedRef.current) setSaving(false);
    }
  });

  const confirmDelete = async () => {
    setDeleting(true);
    try {
      await websiteService.deleteWebsite(id);
      toast.success(`"${website?.projectName || 'Website'}" was deleted.`);
      navigate(ROUTES.websites, { replace: true });
    } catch (error) {
      toast.error(getApiError(error).message);
      setDeleting(false);
      setDeleteOpen(false);
    }
  };

  if (loading && !website) {
    return (
      <div className="space-y-6">
        <PageHeader eyebrow="Website" title="Website details" />
        <PageLoader label="Loading website…" />
      </div>
    );
  }

  if (loadError && !website) {
    return (
      <div className="space-y-6">
        <PageHeader eyebrow="Website" title="Website details" />
        {loadError.status === 404 ? (
          <EmptyState
            icon={AlertCircle}
            title="Website not found"
            description="This website may have been deleted, or it belongs to another account."
            action={
              <ButtonLink to={ROUTES.websites} variant="secondary">
                Back to my websites
              </ButtonLink>
            }
          />
        ) : (
          <Alert variant="error" title="We couldn't load this website">
            <p>{loadError.message}</p>
            <div className="mt-3">
              <Button
                size="sm"
                variant="secondary"
                icon={RefreshCw}
                onClick={retryLoad}
              >
                Try again
              </Button>
            </div>
          </Alert>
        )}
      </div>
    );
  }

  if (!website) return null;

  const currentStatus = status?.status || website.status;
  const currentMeta = STATUS_META[currentStatus] || {
    label: currentStatus || 'Unknown',
    tone: 'neutral',
    description: '',
  };
  const isLive = Boolean(status?.live);
  const isFailed = currentStatus === 'FAILED';
  const liveDeployment = deployments.find((deployment) => deployment.active) || null;
  const latestDeployment = deployments[0] || status?.latestDeployment || null;
  const liveUrl = hostedUrl(website.url);

  return (
    <div className="space-y-6">
      <div className="space-y-2">
        <nav aria-label="Breadcrumb">
          <Link
            to={ROUTES.websites}
            className="rounded text-xs font-medium text-slate-500 transition-colors hover:text-blue-700 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500"
          >
            ← My websites
          </Link>
        </nav>
        <PageHeader
          eyebrow="Website"
          title={website.projectName}
          description={website.description || 'Manage deployments and settings for this website.'}
          actions={
            <>
              {isLive ? (
                <a href={liveUrl} target="_blank" rel="noopener noreferrer" className={SECONDARY_ANCHOR}>
                  <ExternalLink aria-hidden="true" className="h-4 w-4" />
                  Open site
                </a>
              ) : null}
              <Button variant="secondary" icon={Pencil} onClick={() => setEditOpen(true)}>
                Edit
              </Button>
              <Button variant="danger-outline" icon={Trash2} onClick={() => setDeleteOpen(true)}>
                Delete
              </Button>
              <ButtonLink to={`${ROUTES.upload}?websiteId=${encodeURIComponent(website.id)}`} icon={UploadCloud}>
                Upload new version
              </ButtonLink>
            </>
          }
        />
      </div>

      {loadError ? (
        <Alert variant="warning">
          Showing the last loaded data. {loadError.message}
        </Alert>
      ) : null}

      <div className="grid gap-5 lg:grid-cols-3">
        <Card className="p-5 sm:p-6 lg:col-span-2">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <h2 className="text-sm font-semibold text-zeno-ink">Deployment status</h2>
              <p className="mt-0.5 text-xs text-zeno-muted">
                Current state of the latest deployment.
              </p>
            </div>
            <StatusBadge status={currentStatus} />
          </div>

          <p className="mt-3 text-sm leading-6 text-slate-600">{currentMeta.description}</p>

          {isFailed && latestDeployment?.errorMessage ? (
            <Alert variant="error" title="Latest deployment failed" className="mt-4">
              {latestDeployment.errorMessage}
            </Alert>
          ) : null}
          {isFailed && isLive ? (
            <p className="mt-3 text-sm leading-6 text-slate-600">
              Your previously published release (version {status?.activeVersion}) is still live
              and serving visitors.
            </p>
          ) : null}

          <dl className="mt-5 grid gap-4 sm:grid-cols-3">
            <div>
              <dt className="text-xs font-medium uppercase tracking-wider text-slate-400">
                Active release
              </dt>
              <dd className="mt-1 text-sm font-medium text-zeno-ink">
                {isLive ? `Version ${status?.activeVersion}` : 'Not published yet'}
              </dd>
            </div>
            <div>
              <dt className="text-xs font-medium uppercase tracking-wider text-slate-400">
                Entry file
              </dt>
              <dd className="mt-1 font-mono text-sm text-zeno-ink">
                {website.entryFile || 'index.html'}
              </dd>
            </div>
            <div>
              <dt className="text-xs font-medium uppercase tracking-wider text-slate-400">
                Active release size
              </dt>
              <dd className="mt-1 text-sm font-medium text-zeno-ink">
                {isLive && liveDeployment
                  ? `${liveDeployment.fileCount} ${liveDeployment.fileCount === 1 ? 'file' : 'files'} · ${formatBytes(liveDeployment.totalSize)}`
                  : '—'}
              </dd>
            </div>
          </dl>

          <div className="mt-5">
            <p className="text-xs font-medium uppercase tracking-wider text-slate-400">
              Hosted URL
            </p>
            <div className="mt-1.5 flex items-center gap-2 rounded-xl border border-zeno-border bg-slate-50 p-1.5 pl-3">
              <span className="min-w-0 flex-1 truncate font-mono text-xs text-slate-700" title={liveUrl}>
                {liveUrl}
              </span>
              <Button
                variant="secondary"
                size="sm"
                icon={copied ? Check : Copy}
                onClick={() => handleCopy(liveUrl)}
              >
                {copied ? 'Copied' : 'Copy'}
              </Button>
            </div>
            {!isLive ? (
              <p className="mt-2 text-xs text-zeno-muted">
                This URL will start serving your website once a release is published.
              </p>
            ) : null}
          </div>
        </Card>

        <Card className="p-5 sm:p-6">
          <div className="flex items-center justify-between gap-3">
            <h2 className="text-sm font-semibold text-zeno-ink">Details</h2>
            <Button
              variant="ghost"
              size="sm"
              icon={RefreshCw}
              loading={refreshing}
              onClick={handleRefresh}
              aria-label="Refresh website details"
            >
              Refresh
            </Button>
          </div>
          <dl className="mt-3 space-y-4 text-sm">
            <div>
              <dt className="text-xs font-medium uppercase tracking-wider text-slate-400">
                Description
              </dt>
              <dd className="mt-1 leading-6 text-slate-600">
                {website.description || 'No description provided.'}
              </dd>
            </div>
            <div>
              <dt className="text-xs font-medium uppercase tracking-wider text-slate-400">Slug</dt>
              <dd className="mt-1 font-mono text-xs text-slate-700">{website.projectSlug}</dd>
            </div>
            <div>
              <dt className="text-xs font-medium uppercase tracking-wider text-slate-400">
                Created
              </dt>
              <dd className="mt-1 text-slate-600">{formatDateTime(website.createdAt)}</dd>
            </div>
            <div>
              <dt className="text-xs font-medium uppercase tracking-wider text-slate-400">
                Last updated
              </dt>
              <dd className="mt-1 text-slate-600">
                <span title={formatDateTime(website.updatedAt)}>
                  {formatRelativeTime(website.updatedAt)}
                </span>
              </dd>
            </div>
          </dl>
        </Card>
      </div>

      <Card className="p-5 sm:p-6">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="text-sm font-semibold text-zeno-ink">Deployment history</h2>
            <p className="mt-0.5 text-xs text-zeno-muted">
              {deployments.length} {deployments.length === 1 ? 'deployment' : 'deployments'} · newest
              first
            </p>
          </div>
        </div>
        <div className="mt-5">
          {deployments.length > 0 ? (
            <DeploymentTimeline deployments={deployments} />
          ) : (
            <EmptyState
              icon={Rocket}
              title="No deployments yet"
              description="Upload a ZIP archive to publish the first version of this website."
              action={
                <ButtonLink
                  to={`${ROUTES.upload}?websiteId=${encodeURIComponent(website.id)}`}
                  icon={UploadCloud}
                >
                  Upload a version
                </ButtonLink>
              }
              className="border-0 bg-transparent py-6"
            />
          )}
        </div>
      </Card>

      <Modal
        open={editOpen}
        onClose={() => {
          if (!saving) setEditOpen(false);
        }}
        title="Edit website"
        description="Update the name, slug and description shown in your account."
        footer={
          <>
            <Button variant="secondary" onClick={() => setEditOpen(false)} disabled={saving}>
              Cancel
            </Button>
            <Button type="submit" form="edit-website-form" loading={saving}>
              Save changes
            </Button>
          </>
        }
      >
        <form id="edit-website-form" onSubmit={submitEdit} noValidate className="space-y-4">
          {editError ? (
            <Alert variant="error" role="alert">
              {editError}
            </Alert>
          ) : null}
          <TextField
            label="Project name"
            id="edit-project-name"
            type="text"
            maxLength={80}
            required
            error={editForm.formState.errors.projectName?.message}
            {...editForm.register('projectName', { validate: validateProjectName })}
          />
          <TextField
            label="Project slug"
            id="edit-project-slug"
            type="text"
            maxLength={60}
            required
            hint="Changing the slug moves the hosted URL. Your files move with it automatically."
            error={editForm.formState.errors.projectSlug?.message}
            {...editForm.register('projectSlug', {
              validate: (value) => validateProjectSlug(value, { optional: false }),
            })}
          />
          <Textarea
            label="Description"
            id="edit-description"
            rows={3}
            placeholder="Optional description."
            hint={`${descriptionValue.length}/500 characters`}
            error={editForm.formState.errors.description?.message}
            {...editForm.register('description', { validate: validateDescription })}
          />
        </form>
      </Modal>

      <ConfirmDialog
        open={deleteOpen}
        title="Delete website"
        confirmLabel="Delete website"
        cancelLabel="Keep website"
        loading={deleting}
        onCancel={() => {
          if (!deleting) setDeleteOpen(false);
        }}
        onConfirm={confirmDelete}
      >
        <p>
          Are you sure you want to delete{' '}
          <span className="font-semibold text-zeno-ink">{website.projectName}</span>?
        </p>
        <p className="mt-2">
          This permanently removes the hosted website, all {deployments.length}{' '}
          {deployments.length === 1 ? 'deployment' : 'deployments'} and the stored files. This
          action cannot be undone.
        </p>
      </ConfirmDialog>
    </div>
  );
}
