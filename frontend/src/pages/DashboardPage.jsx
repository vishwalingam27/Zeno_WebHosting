import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertCircle,
  ArrowRight,
  CheckCircle2,
  Globe,
  Hourglass,
  Plus,
  RefreshCw,
  Rocket,
  UploadCloud,
} from 'lucide-react';
import { ActivityFeed } from '../components/common/ActivityFeed';
import { PageHeader } from '../components/common/PageHeader';
import { StatCard } from '../components/common/StatCard';
import { Alert } from '../components/ui/Alert';
import { Button, ButtonLink } from '../components/ui/Button';
import { Card } from '../components/ui/Card';
import { EmptyState } from '../components/ui/EmptyState';
import { Skeleton } from '../components/ui/Skeleton';
import { useAuth } from '../hooks/useAuth';
import { usePolling } from '../hooks/usePolling';
import { getApiError } from '../services/api';
import { websiteService } from '../services/websiteService';
import { ROUTES } from '../utils/constants';

const POLL_INTERVAL_MS = 4000;

function DashboardSkeleton() {
  return (
    <div className="space-y-6" aria-hidden="true">
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {[0, 1, 2, 3].map((index) => (
          <Skeleton key={index} className="h-[7.5rem]" />
        ))}
      </div>
      <Skeleton className="h-64" />
    </div>
  );
}

/**
 * Authenticated home page: account-wide counts, quick actions and the most
 * recent deployments. Counts refresh automatically while a deployment is in
 * progress.
 */
export default function DashboardPage() {
  const { user } = useAuth();
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState(null);
  const [reloadKey, setReloadKey] = useState(0);
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  // Initial load and retries. State is only updated from the async callbacks.
  useEffect(() => {
    let cancelled = false;
    websiteService
      .getDashboard()
      .then((result) => {
        if (cancelled) return;
        setData(result);
        setError(null);
        setLoading(false);
      })
      .catch((err) => {
        if (cancelled) return;
        setError(getApiError(err));
        setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [reloadKey]);

  const retry = () => {
    setLoading(true);
    setError(null);
    setReloadKey((value) => value + 1);
  };

  const handleRefresh = async () => {
    setRefreshing(true);
    try {
      const result = await websiteService.getDashboard();
      if (!mountedRef.current) return;
      setData(result);
      setError(null);
    } catch (err) {
      if (!mountedRef.current) return;
      setError(getApiError(err));
    } finally {
      if (mountedRef.current) setRefreshing(false);
    }
  };

  const inProgress = data?.inProgressWebsites ?? 0;

  usePolling(
    async () => {
      const result = await websiteService.getDashboard();
      if (!mountedRef.current) return false;
      setData(result);
      return result.inProgressWebsites === 0 ? false : true;
    },
    { enabled: inProgress > 0, intervalMs: POLL_INTERVAL_MS, immediate: false },
  );

  const firstName = (user?.fullName || user?.username || '').trim().split(/\s+/)[0];
  const hasWebsites = (data?.totalWebsites ?? 0) > 0;

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Dashboard"
        title={firstName ? `Welcome back, ${firstName}` : 'Welcome back'}
        description="An overview of your websites, live releases and recent deployment activity."
        actions={
          <>
            <Button
              variant="secondary"
              icon={RefreshCw}
              onClick={handleRefresh}
              loading={refreshing}
              disabled={loading}
            >
              Refresh
            </Button>
            <ButtonLink to={ROUTES.upload} icon={Plus}>
              Upload website
            </ButtonLink>
          </>
        }
      />

      {loading ? (
        <DashboardSkeleton />
      ) : error && !data ? (
        <Alert variant="error" title="We couldn't load your dashboard">
          <p>{error.message}</p>
          <div className="mt-3">
            <Button size="sm" variant="secondary" onClick={retry} icon={RefreshCw}>
              Try again
            </Button>
          </div>
        </Alert>
      ) : data ? (
        <>
          {error ? (
            <Alert variant="warning">
              Some dashboard information may be out of date. {error.message}
            </Alert>
          ) : null}

          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <StatCard
              label="Total websites"
              value={data.totalWebsites}
              icon={Globe}
              tone="blue"
              hint="Projects in your account"
            />
            <StatCard
              label="Published"
              value={data.publishedWebsites}
              icon={CheckCircle2}
              tone="green"
              hint="Currently live"
            />
            <StatCard
              label="In progress"
              value={data.inProgressWebsites}
              icon={Hourglass}
              tone="amber"
              hint="Uploading, validating or deploying"
            />
            <StatCard
              label="Failed"
              value={data.failedWebsites}
              icon={AlertCircle}
              tone="red"
              hint="Need attention"
            />
          </div>

          <div className="grid gap-5 lg:grid-cols-3">
            <Card className="overflow-hidden lg:col-span-2">
              <div className="flex items-center justify-between gap-3 border-b border-zeno-border px-4 py-3.5 sm:px-5">
                <div>
                  <h2 className="text-sm font-semibold text-zeno-ink">Recent deployments</h2>
                  <p className="mt-0.5 text-xs text-zeno-muted">
                    The five latest deployments across all of your websites.
                  </p>
                </div>
                <Link
                  to={ROUTES.websites}
                  className="inline-flex shrink-0 items-center gap-1 rounded text-xs font-medium text-blue-700 transition-colors hover:text-blue-800 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500"
                >
                  View all
                  <ArrowRight aria-hidden="true" className="h-3.5 w-3.5" />
                </Link>
              </div>
              {data.recentDeployments?.length ? (
                <ActivityFeed items={data.recentDeployments} />
              ) : (
                <div className="px-4 py-8 sm:px-5">
                  <EmptyState
                    icon={Rocket}
                    title="No deployments yet"
                    description="Upload a ZIP archive containing an index.html file to publish your first static website."
                    action={
                      <ButtonLink to={ROUTES.upload} icon={UploadCloud}>
                        Upload your first website
                      </ButtonLink>
                    }
                    className="border-0 bg-transparent py-6"
                  />
                </div>
              )}
            </Card>

            <Card className="p-5">
              <h2 className="text-sm font-semibold text-zeno-ink">Quick actions</h2>
              <p className="mt-0.5 text-xs text-zeno-muted">Jump straight to common tasks.</p>
              <div className="mt-4 flex flex-col gap-2.5">
                <ButtonLink to={ROUTES.upload} fullWidth icon={UploadCloud}>
                  Upload a website
                </ButtonLink>
                <ButtonLink to={ROUTES.websites} fullWidth variant="secondary" icon={Globe}>
                  Manage my websites
                </ButtonLink>
                <ButtonLink
                  to={ROUTES.settings}
                  fullWidth
                  variant="secondary"
                  icon={CheckCircle2}
                >
                  Profile &amp; settings
                </ButtonLink>
              </div>
              {!hasWebsites ? (
                <p className="mt-4 rounded-lg border border-blue-100 bg-blue-50/60 px-3 py-2.5 text-xs leading-5 text-blue-900">
                  Tip: your ZIP must contain <code className="font-mono">index.html</code> at the
                  top level. Up to 500 files and 50 MB extracted are supported.
                </p>
              ) : null}
            </Card>
          </div>
        </>
      ) : null}
    </div>
  );
}
