import { Loader2 } from 'lucide-react';

const SIZES = {
  sm: 'h-4 w-4',
  md: 'h-5 w-5',
  lg: 'h-8 w-8',
};

export function Spinner({ size = 'md', className = '' }) {
  return <Loader2 aria-hidden="true" className={`animate-spin ${SIZES[size] || SIZES.md} ${className}`} />;
}

export function PageLoader({ label = 'Loading…' }) {
  return (
    <div className="flex min-h-[50vh] flex-col items-center justify-center gap-3 text-zeno-muted" role="status">
      <Spinner size="lg" className="text-blue-600" />
      <span className="text-sm">{label}</span>
    </div>
  );
}
