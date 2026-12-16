import { Link } from 'react-router-dom';
import { Spinner } from './Spinner';

const VARIANTS = {
  primary: 'bg-zeno-accent text-black hover:bg-zeno-accent-hover focus-visible:ring-zeno-accent/40',
  secondary:
    'border border-zeno-border bg-zeno-surface text-zeno-ink hover:bg-slate-100 hover:border-slate-300/50 focus-visible:ring-zeno-accent/40',
  ghost: 'text-slate-600 hover:bg-slate-100 hover:text-zeno-ink focus-visible:ring-zeno-accent/40',
  danger: 'bg-red-500 text-black hover:bg-red-400 focus-visible:ring-red-500/40',
  'danger-outline':
    'border border-red-200 bg-zeno-surface text-red-700 hover:bg-red-50 focus-visible:ring-red-500/40',
};

const SIZES = {
  sm: 'h-8 gap-1.5 px-3 text-xs',
  md: 'h-10 gap-2 px-4 text-sm',
  lg: 'h-11 gap-2 px-5 text-sm',
};

const BASE =
  'inline-flex items-center justify-center rounded-lg font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 disabled:cursor-not-allowed disabled:opacity-60';

function buttonClasses({ variant, size, fullWidth, className }) {
  return [
    BASE,
    VARIANTS[variant] || VARIANTS.primary,
    SIZES[size] || SIZES.md,
    fullWidth ? 'w-full' : '',
    className,
  ]
    .filter(Boolean)
    .join(' ');
}

export function Button({
  variant = 'primary',
  size = 'md',
  type = 'button',
  loading = false,
  disabled = false,
  icon: Icon,
  iconRight: IconRight,
  fullWidth = false,
  className = '',
  children,
  ...props
}) {
  return (
    <button
      type={type}
      disabled={disabled || loading}
      className={buttonClasses({ variant, size, fullWidth, className })}
      {...props}
    >
      {loading ? (
        <Spinner size="sm" />
      ) : Icon ? (
        <Icon aria-hidden="true" className="h-4 w-4 shrink-0" />
      ) : null}
      {children}
      {!loading && IconRight ? <IconRight aria-hidden="true" className="h-4 w-4 shrink-0" /> : null}
    </button>
  );
}

export function ButtonLink({
  variant = 'primary',
  size = 'md',
  icon: Icon,
  iconRight: IconRight,
  fullWidth = false,
  className = '',
  children,
  ...props
}) {
  return (
    <Link className={buttonClasses({ variant, size, fullWidth, className })} {...props}>
      {Icon ? <Icon aria-hidden="true" className="h-4 w-4 shrink-0" /> : null}
      {children}
      {IconRight ? <IconRight aria-hidden="true" className="h-4 w-4 shrink-0" /> : null}
    </Link>
  );
}
