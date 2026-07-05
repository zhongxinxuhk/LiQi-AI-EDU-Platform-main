export function RouteLoadingSkeleton() {
  return (
    <div className="page-transition-shell space-y-5">
      <div className="flex items-center justify-between">
        <div className="space-y-2">
          <div className="h-6 w-44 rounded-md bg-muted loading-shimmer" />
          <div className="h-3 w-64 rounded-md bg-muted loading-shimmer" />
        </div>
        <div className="hidden h-9 w-24 rounded-md bg-muted loading-shimmer sm:block" />
      </div>

      <div className="grid gap-4 md:grid-cols-3">
        {Array.from({ length: 3 }).map((_, index) => (
          <div key={index} className="rounded-lg border bg-card p-4 shadow-sm">
            <div className="flex items-center gap-3">
              <div className="size-9 rounded-lg bg-muted loading-shimmer" />
              <div className="h-4 w-24 rounded-md bg-muted loading-shimmer" />
            </div>
            <div className="mt-5 h-8 w-20 rounded-md bg-muted loading-shimmer" />
            <div className="mt-3 h-3 w-full rounded-md bg-muted loading-shimmer" />
            <div className="mt-2 h-3 w-3/4 rounded-md bg-muted loading-shimmer" />
          </div>
        ))}
      </div>

      <div className="rounded-lg border bg-card p-5 shadow-sm">
        <div className="flex items-center justify-between gap-4">
          <div className="h-4 w-32 rounded-md bg-muted loading-shimmer" />
          <div className="hidden h-7 w-20 rounded-md bg-muted loading-shimmer sm:block" />
        </div>
        <div className="mt-5 grid gap-3">
          {Array.from({ length: 5 }).map((_, index) => (
            <div key={index} className="flex items-center gap-3">
              <div className="size-8 rounded-md bg-muted loading-shimmer" />
              <div className="h-3 flex-1 rounded-md bg-muted loading-shimmer" />
              <div className="h-3 w-20 rounded-md bg-muted loading-shimmer" />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
