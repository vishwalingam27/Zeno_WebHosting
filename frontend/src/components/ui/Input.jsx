export function Input({ invalid = false, className = '', ...props }) {
  return (
    <input
      aria-invalid={invalid || undefined}
      className={`block w-full rounded-lg border bg-zeno-surface px-3 py-2 text-sm text-zeno-ink placeholder:text-slate-400 transition-colors focus:outline-none focus:ring-2 disabled:cursor-not-allowed disabled:bg-slate-50 disabled:text-slate-500 ${
        invalid
          ? 'border-red-300 focus:border-red-400 focus:ring-red-500/20'
          : 'border-zeno-border focus:border-blue-500 focus:ring-blue-500/20'
      } ${className}`}
      {...props}
    />
  );
}
