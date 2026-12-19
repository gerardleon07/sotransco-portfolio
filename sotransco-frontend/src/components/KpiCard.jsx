
export function KpiCard({ title, value, loading }) {
  return (
    <div className="bg-card border border-border p-3 sm:p-4 rounded-xl flex flex-col justify-between transition-all duration-200 hover:border-control">
      <span className="text-xs font-semibold tracking-wide text-muted uppercase">
        {title}
      </span>
      <div className="mt-2 flex items-baseline">
        {loading ? (
          <div className="h-8 w-24 bg-subtle animate-pulse rounded" />
        ) : (
          <span className="text-lg sm:text-xl font-semibold tracking-tight text-main tabular-nums">
            {value}
          </span>
        )}
      </div>
    </div>
  );
}
