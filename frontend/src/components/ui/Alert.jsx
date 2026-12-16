import { AlertCircle, CheckCircle2, Info, TriangleAlert } from 'lucide-react';

const VARIANTS = {
  info: { container: 'border-blue-100 bg-blue-50/60 text-blue-900', icon: Info, iconClass: 'text-blue-600' },
  success: {
    container: 'border-emerald-100 bg-emerald-50/70 text-emerald-900',
    icon: CheckCircle2,
    iconClass: 'text-emerald-600',
  },
  warning: {
    container: 'border-amber-200 bg-amber-50 text-amber-900',
    icon: TriangleAlert,
    iconClass: 'text-amber-600',
  },
  error: { container: 'border-red-200 bg-red-50 text-red-900', icon: AlertCircle, iconClass: 'text-red-600' },
};

export function Alert({ variant = 'info', title, children, className = '', ...props }) {
  const style = VARIANTS[variant] || VARIANTS.info;
  const Icon = style.icon;
  return (
    <div
      role={variant === 'error' ? 'alert' : undefined}
      className={`flex items-start gap-3 rounded-xl border p-3.5 text-sm ${style.container} ${className}`}
      {...props}
    >
      <Icon aria-hidden="true" className={`mt-0.5 h-5 w-5 shrink-0 ${style.iconClass}`} />
      <div className="min-w-0 flex-1">
        {title ? <p className="font-semibold">{title}</p> : null}
        {children ? <div className={`leading-6 ${title ? 'mt-0.5' : ''}`}>{children}</div> : null}
      </div>
    </div>
  );
}
