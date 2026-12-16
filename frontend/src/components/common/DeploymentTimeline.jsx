import { AlertCircle, CheckCircle2, Clock, FileArchive, HardDrive, Loader2 } from 'lucide-react';
import { StatusBadge } from '../ui/StatusBadge';
import { DEPLOYMENT_STATUS, STATUS_META, isInProgressStatus } from '../../utils/constants';
import { formatBytes, formatDateTime, formatRelativeTime } from '../../utils/format';

/**
 * Vertical timeline of a website's deployment history (newest first), used on
 * the website details page.
 */
export function DeploymentTimeline({ deployments }) {
  if (!deployments?.length) return null;
  return (
    <ol className="space-y-0">
      {deployments.map((deployment, index) => {
        const isLast = index === deployments.length - 1;
        const isPublished = deployment.status === DEPLOYMENT_STATUS.PUBLISHED;
        const isFailed = deployment.status === DEPLOYMENT_STATUS.FAILED;
        const meta = STATUS_META[deployment.status];
        return (
          <li key={deployment.id} className="flex gap-4 pb-5 last:pb-0">
            <div className="flex flex-col items-center">
              <span
                className={`mt-1 flex h-7 w-7 shrink-0 items-center justify-center rounded-full border ${
                  isPublished
                    ? 'border-emerald-200 bg-emerald-50 text-emerald-600'
                    : isFailed
                      ? 'border-red-200 bg-red-50 text-red-600'
                      : 'border-blue-200 bg-blue-50 text-blue-600'
                }`}
              >
                {isPublished ? (
                  <CheckCircle2 aria-hidden="true" className="h-3.5 w-3.5" />
                ) : isFailed ? (
                  <AlertCircle aria-hidden="true" className="h-3.5 w-3.5" />
                ) : (
                  <Loader2 aria-hidden="true" className="h-3.5 w-3.5 animate-spin" />
                )}
              </span>
              {!isLast ? <span aria-hidden="true" className="mt-1 w-px flex-1 bg-zeno-border" /> : null}
            </div>
            <div className="min-w-0 flex-1 rounded-xl border border-zeno-border bg-zeno-surface p-4 shadow-sm shadow-slate-900/[0.02]">
              <div className="flex flex-wrap items-center gap-2">
                <p className="text-sm font-semibold text-zeno-ink">Version {deployment.deploymentVersion}</p>
                <StatusBadge status={deployment.status} />
                {deployment.active ? (
                  <span className="inline-flex items-center rounded-full border border-blue-100 bg-blue-50 px-2 py-0.5 text-[11px] font-semibold text-blue-700">
                    Active release
                  </span>
                ) : null}
              </div>
              {meta && isInProgressStatus(deployment.status) ? (
                <p className="mt-1 text-xs text-zeno-muted">{meta.description}</p>
              ) : null}
              <dl className="mt-3 flex flex-wrap gap-x-5 gap-y-1.5 text-xs text-slate-600">
                <div className="flex items-center gap-1.5">
                  <Clock aria-hidden="true" className="h-3.5 w-3.5 text-slate-400" />
                  <dt className="sr-only">Uploaded</dt>
                  <dd title={formatDateTime(deployment.uploadedAt)}>
                    Uploaded {formatRelativeTime(deployment.uploadedAt)}
                  </dd>
                </div>
                {deployment.deployedAt ? (
                  <div className="flex items-center gap-1.5">
                    <dt className="sr-only">Published</dt>
                    <dd>Published {formatDateTime(deployment.deployedAt)}</dd>
                  </div>
                ) : null}
                {deployment.fileCount != null ? (
                  <div className="flex items-center gap-1.5">
                    <FileArchive aria-hidden="true" className="h-3.5 w-3.5 text-slate-400" />
                    <dt className="sr-only">Files</dt>
                    <dd>
                      {deployment.fileCount} {deployment.fileCount === 1 ? 'file' : 'files'}
                    </dd>
                  </div>
                ) : null}
                {deployment.totalSize != null ? (
                  <div className="flex items-center gap-1.5">
                    <HardDrive aria-hidden="true" className="h-3.5 w-3.5 text-slate-400" />
                    <dt className="sr-only">Total size</dt>
                    <dd>{formatBytes(deployment.totalSize)}</dd>
                  </div>
                ) : null}
              </dl>
              {deployment.errorMessage ? (
                <div className="mt-3 flex items-start gap-2 rounded-lg border border-red-100 bg-red-50 px-3 py-2 text-xs leading-5 text-red-800">
                  <AlertCircle aria-hidden="true" className="mt-0.5 h-3.5 w-3.5 shrink-0 text-red-600" />
                  <p>
                    <span className="font-semibold">Deployment failed:</span> {deployment.errorMessage}
                  </p>
                </div>
              ) : null}
            </div>
          </li>
        );
      })}
    </ol>
  );
}
