import { ArrowUpRight, Rocket } from 'lucide-react';
import { Link } from 'react-router-dom';
import { StatusBadge } from '../ui/StatusBadge';
import { ROUTES } from '../../utils/constants';
import { formatRelativeTime } from '../../utils/format';

/**
 * Compact list of the most recent deployments across all of a user's websites
 * (dashboard activity feed).
 */
export function ActivityFeed({ items }) {
  return (
    <ul className="divide-y divide-zeno-border">
      {items.map((item) => (
        <li key={item.deploymentId}>
          <Link
            to={ROUTES.websiteDetails(item.websiteId)}
            className="flex items-center gap-3 px-4 py-3 transition-colors hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-blue-500 sm:px-5"
          >
            <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-slate-100 text-slate-500">
              <Rocket aria-hidden="true" className="h-4 w-4" />
            </span>
            <div className="min-w-0 flex-1">
              <p className="truncate text-sm font-medium text-zeno-ink">{item.projectName}</p>
              <p className="text-xs text-zeno-muted">
                Version {item.version} · {formatRelativeTime(item.uploadedAt || item.deployedAt)}
              </p>
            </div>
            <StatusBadge status={item.status} />
            <ArrowUpRight aria-hidden="true" className="hidden h-4 w-4 shrink-0 text-slate-300 sm:block" />
          </Link>
        </li>
      ))}
    </ul>
  );
}
