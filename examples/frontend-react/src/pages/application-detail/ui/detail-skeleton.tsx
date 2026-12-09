import { Skeleton } from "@/shared/ui";

/** Placeholder for the summary and the progress card while the case loads. */
export function DetailSkeleton() {
  return (
    <div className="grid gap-6 md:grid-cols-[2fr_1fr]">
      <Skeleton className="h-64 w-full" />
      <Skeleton className="h-64 w-full" />
    </div>
  );
}
