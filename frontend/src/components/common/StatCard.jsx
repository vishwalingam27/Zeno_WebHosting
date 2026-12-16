const TONES = {
  blue: 'bg-blue-50 text-blue-600',
  green: 'bg-emerald-50 text-emerald-600',
  red: 'bg-red-50 text-red-600',
  amber: 'bg-amber-50 text-amber-600',
};

export function StatCard({ label, value, icon: Icon, tone = 'blue', hint }) {
  return (
    <div className="rounded-xl border border-zeno-border bg-zeno-surface p-4 shadow-sm shadow-slate-900/[0.03] sm:p-5">
      <div className="flex items-center justify-between gap-3">
        <p className="text-sm font-medium text-zeno-muted">{label}</p>
        {Icon ? (
          <span className={`flex h-9 w-9 items-center justify-center rounded-lg ${TONES[tone] || TONES.blue}`}>
            <Icon aria-hidden="true" className="h-4 w-4" />
          </span>
        ) : null}
      </div>
      <p className="mt-2 text-2xl font-semibold tracking-tight text-zeno-ink">{value}</p>
      {hint ? <p className="mt-1 text-xs text-zeno-muted">{hint}</p> : null}
    </div>
  );
}
