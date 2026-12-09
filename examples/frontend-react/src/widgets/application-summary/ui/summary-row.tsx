import type { ReactNode } from "react";

/** One label/value line of the summary card. */
export function SummaryRow({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className="flex justify-between gap-4 border-b border-schwarz/5 py-2 last:border-0">
      <dt className="text-klein text-schwarz/60">{label}</dt>
      <dd className="text-body text-schwarz">{value}</dd>
    </div>
  );
}
