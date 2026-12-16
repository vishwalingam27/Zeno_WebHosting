import { ExternalLink, Eye, Trash2 } from 'lucide-react';
import { Link } from 'react-router-dom';
import { StatusBadge } from '../ui/StatusBadge';
import { DEPLOYMENT_STATUS, ROUTES } from '../../utils/constants';
import { formatRelativeTime, hostedUrl } from '../../utils/format';

const ACTION_LINK =
  'inline-flex h-8 items-center gap-1.5 rounded-lg border border-zeno-border bg-zeno-surface px-2.5 text-xs font-medium text-slate-600 transition-colors hover:bg-slate-50 hover:text-zeno-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500';

/**
 * Responsive website list. Desktop shows a table-like grid with a header row;
 * on small screens each row stacks its cells.
 */
export function WebsiteTable({ websites, onDelete }) {
  return (
    <div className="overflow-hidden rounded-xl border border-zeno-border bg-zeno-surface shadow-sm shadow-slate-900/[0.03]">
      <div className="hidden grid-cols-12 gap-4 border-b border-zeno-border bg-slate-50/70 px-5 py-2.5 text-xs font-semibold uppercase tracking-wide text-slate-500 md:grid">
        <span className="col-span-5">Website</span>
        <span className="col-span-2">Status</span>
        <span className="col-span-2">Last updated</span>
        <span className="col-span-3 text-right">Actions</span>
      </div>
      <ul className="divide-y divide-zeno-border">
        {websites.map((site) => {
          const isLive = site.status === DEPLOYMENT_STATUS.PUBLISHED;
          return (
            <li
              key={site.id}
              className="grid grid-cols-1 gap-3 px-5 py-4 md:grid-cols-12 md:items-center md:gap-4"
            >
              <div className="min-w-0 md:col-span-5">
                <Link
                  to={ROUTES.websiteDetails(site.id)}
                  className="truncate rounded text-sm font-semibold text-zeno-ink transition-colors hover:text-blue-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500"
                >
                  {site.projectName}
                </Link>
                <p className="mt-0.5 truncate font-mono text-xs text-slate-500">{site.url}</p>
                {site.description ? (
                  <p className="mt-1 line-clamp-1 text-xs text-zeno-muted">{site.description}</p>
                ) : null}
              </div>
              <div className="md:col-span-2">
                <StatusBadge status={site.status} />
              </div>
              <div className="text-xs text-zeno-muted md:col-span-2">
                Updated {formatRelativeTime(site.updatedAt)}
              </div>
              <div className="flex flex-wrap items-center gap-1.5 md:col-span-3 md:justify-end">
                <Link
                  to={ROUTES.websiteDetails(site.id)}
                  aria-label={`View details for ${site.projectName}`}
                  className={ACTION_LINK}
                >
                  <Eye aria-hidden="true" className="h-3.5 w-3.5" />
                  View
                </Link>
                {isLive ? (
                  <a
                    href={hostedUrl(site.url)}
                    target="_blank"
                    rel="noopener noreferrer"
                    aria-label={`Open ${site.projectName} in a new tab`}
                    className={ACTION_LINK}
                  >
                    <ExternalLink aria-hidden="true" className="h-3.5 w-3.5" />
                    Open
                  </a>
                ) : null}
                {onDelete ? (
                  <button
                    type="button"
                    onClick={() => onDelete(site)}
                    aria-label={`Delete ${site.projectName}`}
                    title={`Delete ${site.projectName}`}
                    className="inline-flex h-8 w-8 items-center justify-center rounded-lg text-slate-400 transition-colors hover:bg-red-50 hover:text-red-600 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-red-500"
                  >
                    <Trash2 aria-hidden="true" className="h-4 w-4" />
                  </button>
                ) : null}
              </div>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
