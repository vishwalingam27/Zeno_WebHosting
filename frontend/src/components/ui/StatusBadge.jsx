import { AlertCircle, CheckCircle2, Loader2 } from 'lucide-react';
import { DEPLOYMENT_STATUS, STATUS_META } from '../../utils/constants';
import { Badge } from './Badge';

/**
 * Renders a deployment status with its real backend label and icon. Statuses
 * in progress show a spinner; PUBLISHED and FAILED use static icons.
 */
export function StatusBadge({ status, className = '' }) {
  const meta = STATUS_META[status] || { label: status || 'Unknown', tone: 'neutral' };
  const isPublished = status === DEPLOYMENT_STATUS.PUBLISHED;
  const isFailed = status === DEPLOYMENT_STATUS.FAILED;
  const Icon = isPublished ? CheckCircle2 : isFailed ? AlertCircle : Loader2;

  return (
    <Badge tone={meta.tone} className={className}>
      <Icon aria-hidden="true" className={`h-3.5 w-3.5 ${isPublished || isFailed ? '' : 'animate-spin'}`} />
      {meta.label}
    </Badge>
  );
}
