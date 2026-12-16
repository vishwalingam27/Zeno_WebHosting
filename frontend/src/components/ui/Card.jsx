export function Card({ as: Component = 'div', className = '', children, ...props }) {
  return (
    <Component
      className={`rounded-xl border border-zeno-border bg-zeno-surface shadow-sm shadow-slate-900/[0.03] ${className}`}
      {...props}
    >
      {children}
    </Component>
  );
}
