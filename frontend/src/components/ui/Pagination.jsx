import { ChevronLeft, ChevronRight } from 'lucide-react';
import { Button } from './Button';

export function Pagination({ page, totalPages, totalElements, pageSize, onPageChange, className = '' }) {
  if (!totalPages || totalPages <= 1) {
    if (!totalElements) return null;
    return (
      <p className={`text-xs text-zeno-muted ${className}`}>
        Showing {totalElements} {totalElements === 1 ? 'website' : 'websites'}
      </p>
    );
  }
  const from = page * pageSize + 1;
  const to = Math.min(totalElements, (page + 1) * pageSize);
  return (
    <nav aria-label="Pagination" className={`flex flex-wrap items-center justify-between gap-3 ${className}`}>
      <p className="text-xs text-zeno-muted">
        Showing <span className="font-medium text-zeno-ink">{from}</span>–
        <span className="font-medium text-zeno-ink">{to}</span> of{' '}
        <span className="font-medium text-zeno-ink">{totalElements}</span>
      </p>
      <div className="flex items-center gap-2">
        <Button
          variant="secondary"
          size="sm"
          icon={ChevronLeft}
          onClick={() => onPageChange(page - 1)}
          disabled={page <= 0}
        >
          Previous
        </Button>
        <span className="px-1 text-xs font-medium text-slate-600">
          Page {page + 1} of {totalPages}
        </span>
        <Button
          variant="secondary"
          size="sm"
          iconRight={ChevronRight}
          onClick={() => onPageChange(page + 1)}
          disabled={page >= totalPages - 1}
        >
          Next
        </Button>
      </div>
    </nav>
  );
}
