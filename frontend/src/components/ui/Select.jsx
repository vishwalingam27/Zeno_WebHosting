export function Select({ className = '', children, ...props }) {
  return (
    <select
      className={`h-10 rounded-lg border border-zeno-border bg-zeno-surface px-3 text-sm text-zeno-ink transition-colors focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500/20 ${className}`}
      {...props}
    >
      {children}
    </select>
  );
}
