import { useEffect, useMemo, useRef, useState } from 'react';
import { Globe, Plus, RefreshCw, Search, X } from 'lucide-react';
import { PageHeader } from '../components/common/PageHeader';
import { WebsiteTable } from '../components/common/WebsiteTable';
import { Alert } from '../components/ui/Alert';
import { Button, ButtonLink } from '../components/ui/Button';
import { ConfirmDialog } from '../components/ui/ConfirmDialog';
import { EmptyState } from '../components/ui/EmptyState';
import { Pagination } from '../components/ui/Pagination';
import { Select } from '../components/ui/Select';
import { Skeleton } from '../components/ui/Skeleton';
import { usePolling } from '../hooks/usePolling';
import { useToast } from '../hooks/useToast';
import { getApiError } from '../services/api';
import { websiteService } from '../services/websiteService';
import {
  DEFAULT_PAGE_SIZE,
  ROUTES,
  SEARCH_DEBOUNCE_MS,
  SORT_OPTIONS,
  STATUS_FILTER_OPTIONS,
  isInProgressStatus,
} from '../utils/constants';

const LIST_POLL_INTERVAL_MS = 4000;
const DEFAULT_SORT = SORT_OPTIONS[0].value;

function ListSkeleton() {
  return (
    <div
      className="overflow-hidden rounded-xl border border-zeno-border bg-zeno-surface"
      aria-hidden="true"
    >
      <div className="hidden h-10 border-b border-zeno-border bg-slate-50/70 md:block" />
      <div className="divide-y divide-zeno-border">
        {[0, 1, 2, 3].map((index) => (
          <div key={index} className="flex items-center gap-4 px-5 py-4">
            <div className="flex-1 space-y-2">
              <Skeleton className="h-4 w-40" />
              <Skeleton className="h-3 w-56" />
            </div>
            <Skeleton className="h-5 w-20 rounded-full" />
            <Skeleton className="hidden h-3 w-24 sm:block" />
          </div>
        ))}
      </div>
    </div>
  );
}

/**
 * Paginated, searchable and filterable list of the signed-in user's websites.
 */
export default function MyWebsitesPage() {
  const toast = useToast();
  const [searchInput, setSearchInput] = useState('');
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState('ALL');
  const [sort, setSort] = useState(DEFAULT_SORT);
  const [page, setPage] = useState(0);
  const [reloadKey, setReloadKey] = useState(0);

  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [fetching, setFetching] = useState(false);
  const [error, setError] = useState(null);

  const [deleteTarget, setDeleteTarget] = useState(null);
  const [deleting, setDeleting] = useState(false);

  const searchRef = useRef('');
  const requestIdRef = useRef(0);
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  // Debounce the search box, then restart from the first page when it changes.
  useEffect(() => {
    const timer = setTimeout(() => {
      const next = searchInput.trim();
      if (next !== searchRef.current) {
        searchRef.current = next;
        setSearch(next);
        setPage(0);
        setFetching(true);
      }
    }, SEARCH_DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [searchInput]);

  const params = useMemo(
    () => ({ page, size: DEFAULT_PAGE_SIZE, search, status, sort }),
    [page, search, status, sort],
  );

  // Fetch whenever the query changes or a reload is requested. State is only
  // updated from the async callbacks so stale responses can never win.
  useEffect(() => {
    const requestId = requestIdRef.current + 1;
    requestIdRef.current = requestId;
    let cancelled = false;
    websiteService
      .listWebsites(params)
      .then((result) => {
        if (cancelled || requestId !== requestIdRef.current) return;
        setData(result);
        setError(null);
        setLoading(false);
        setFetching(false);
      })
      .catch((err) => {
        if (cancelled || requestId !== requestIdRef.current) return;
        setError(getApiError(err));
        setLoading(false);
        setFetching(false);
      });
    return () => {
      cancelled = true;
    };
  }, [params, reloadKey]);

  const hasInProgress = Boolean(data?.content?.some((site) => isInProgressStatus(site.status)));

  usePolling(
    async () => {
      const requestId = requestIdRef.current + 1;
      requestIdRef.current = requestId;
      try {
        const result = await websiteService.listWebsites(params);
        if (!mountedRef.current || requestId !== requestIdRef.current) return false;
        setData(result);
        setError(null);
        return result.content.some((site) => isInProgressStatus(site.status));
      } catch {
        return false;
      }
    },
    { enabled: hasInProgress, intervalMs: LIST_POLL_INTERVAL_MS, immediate: false },
  );

  const hasFilters = Boolean(search) || status !== 'ALL' || sort !== DEFAULT_SORT;

  const retry = () => {
    setLoading(true);
    setError(null);
    setFetching(true);
    setReloadKey((value) => value + 1);
  };

  const handleRefresh = async () => {
    const requestId = requestIdRef.current + 1;
    requestIdRef.current = requestId;
    setFetching(true);
    try {
      const result = await websiteService.listWebsites(params);
      if (!mountedRef.current || requestId !== requestIdRef.current) return;
      setData(result);
      setError(null);
      setFetching(false);
    } catch (err) {
      if (!mountedRef.current || requestId !== requestIdRef.current) return;
      const apiError = getApiError(err);
      setFetching(false);
      if (data) {
        toast.error(apiError.message);
      } else {
        setError(apiError);
        setLoading(false);
      }
    }
  };

  const clearFilters = () => {
    searchRef.current = '';
    setSearchInput('');
    setSearch('');
    setStatus('ALL');
    setSort(DEFAULT_SORT);
    setPage(0);
    setFetching(true);
  };

  const handleStatusChange = (event) => {
    setStatus(event.target.value);
    setPage(0);
    setFetching(true);
  };

  const handleSortChange = (event) => {
    setSort(event.target.value);
    setPage(0);
    setFetching(true);
  };

  const handlePageChange = (nextPage) => {
    setPage(nextPage);
    setFetching(true);
  };

  const handleDelete = async () => {
    if (!deleteTarget) return;
    setDeleting(true);
    try {
      await websiteService.deleteWebsite(deleteTarget.id);
      toast.success(`"${deleteTarget.projectName}" was deleted.`, 'Website deleted');
      setDeleteTarget(null);
      if (data?.content?.length === 1 && page > 0) {
        setPage(page - 1);
        setFetching(true);
      } else {
        setFetching(true);
        setReloadKey((value) => value + 1);
      }
    } catch (err) {
      toast.error(getApiError(err).message);
      setDeleteTarget(null);
    } finally {
      setDeleting(false);
    }
  };

  const hasData = Boolean(data);
  const isEmptyAccount = hasData && data.totalElements === 0 && !hasFilters;

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Websites"
        title="My websites"
        description="Search, filter and manage every static website in your account."
        actions={
          <>
            <Button
              variant="secondary"
              icon={RefreshCw}
              onClick={handleRefresh}
              loading={fetching}
              disabled={loading && !hasData}
            >
              Refresh
            </Button>
            <ButtonLink to={ROUTES.upload} icon={Plus}>
              Upload website
            </ButtonLink>
          </>
        }
      />

      <div className="flex flex-col gap-3 rounded-xl border border-zeno-border bg-zeno-surface p-3 sm:flex-row sm:items-center">
        <div className="relative flex-1">
          <Search
            aria-hidden="true"
            className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
          />
          <label htmlFor="websites-search" className="sr-only">
            Search websites
          </label>
          <input
            id="websites-search"
            type="search"
            value={searchInput}
            onChange={(event) => setSearchInput(event.target.value)}
            placeholder="Search by name, slug or description"
            className="block h-10 w-full rounded-lg border border-zeno-border bg-zeno-surface pl-9 pr-3 text-sm text-zeno-ink placeholder:text-slate-400 transition-colors focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500/20"
          />
        </div>
        <div className="flex flex-col gap-2 sm:flex-row">
          <div>
            <label htmlFor="websites-status" className="sr-only">
              Filter by status
            </label>
            <Select
              id="websites-status"
              value={status}
              onChange={handleStatusChange}
              className="w-full sm:w-44"
            >
              {STATUS_FILTER_OPTIONS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </Select>
          </div>
          <div>
            <label htmlFor="websites-sort" className="sr-only">
              Sort websites
            </label>
            <Select
              id="websites-sort"
              value={sort}
              onChange={handleSortChange}
              className="w-full sm:w-48"
            >
              {SORT_OPTIONS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </Select>
          </div>
        </div>
      </div>

      {loading && !hasData ? (
        <ListSkeleton />
      ) : error ? (
        <Alert variant="error" title="We couldn't load your websites">
          <p>{error.message}</p>
          <div className="mt-3">
            <Button size="sm" variant="secondary" icon={RefreshCw} onClick={retry}>
              Try again
            </Button>
          </div>
        </Alert>
      ) : isEmptyAccount ? (
        <EmptyState
          icon={Globe}
          title="You haven't published a website yet"
          description="Upload a ZIP archive with an index.html file at its root and Zeno will validate, extract and host it for you."
          action={
            <ButtonLink to={ROUTES.upload} icon={Plus}>
              Upload your first website
            </ButtonLink>
          }
        />
      ) : hasData && data.content.length === 0 ? (
        <EmptyState
          icon={Search}
          title="No websites match your filters"
          description="Try a different search term or status, or clear the filters to see everything."
          action={
            hasFilters ? (
              <Button variant="secondary" icon={X} onClick={clearFilters}>
                Clear filters
              </Button>
            ) : null
          }
        />
      ) : hasData ? (
        <>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-xs text-zeno-muted" aria-live="polite">
              {fetching
                ? 'Refreshing…'
                : `${data.totalElements} ${data.totalElements === 1 ? 'website' : 'websites'} found`}
            </p>
            {hasFilters ? (
              <button
                type="button"
                onClick={clearFilters}
                className="rounded text-xs font-medium text-blue-700 transition-colors hover:text-blue-800 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500"
              >
                Clear filters
              </button>
            ) : null}
          </div>
          <WebsiteTable websites={data.content} onDelete={setDeleteTarget} />
          <Pagination
            page={data.page}
            totalPages={data.totalPages}
            totalElements={data.totalElements}
            pageSize={data.size}
            onPageChange={handlePageChange}
          />
        </>
      ) : null}

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title="Delete website"
        confirmLabel="Delete website"
        cancelLabel="Keep website"
        loading={deleting}
        onCancel={() => {
          if (!deleting) setDeleteTarget(null);
        }}
        onConfirm={handleDelete}
      >
        {deleteTarget ? (
          <>
            <p>
              Are you sure you want to delete{' '}
              <span className="font-semibold text-zeno-ink">{deleteTarget.projectName}</span>?
            </p>
            <p className="mt-2">
              This permanently removes the hosted website, every deployment version and the
              stored files. This action cannot be undone.
            </p>
          </>
        ) : null}
      </ConfirmDialog>
    </div>
  );
}
