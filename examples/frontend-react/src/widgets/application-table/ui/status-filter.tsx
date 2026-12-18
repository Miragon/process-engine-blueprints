import { useId } from "react";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/shared/ui";
import { useCopy } from "@/shared/i18n";
import { LEASING_STATUSES, statusLabel, type LeasingStatus } from "@/entities/leasing-application";

const ALL = "ALL";

/** The status filter above the application table: one status, or all of them (`null`). */
export function StatusFilter({
  status,
  onStatusChange,
}: {
  status: LeasingStatus | null;
  onStatusChange: (status: LeasingStatus | null) => void;
}) {
  const copy = useCopy();
  const labelId = useId();
  return (
    <div className="flex items-center gap-3">
      <span id={labelId} className="text-klein text-schwarz/60">
        {copy.list.filterLabel}
      </span>
      <Select
        value={status ?? ALL}
        onValueChange={(value) => onStatusChange(value === ALL ? null : (value as LeasingStatus))}
      >
        <SelectTrigger className="w-56" aria-labelledby={labelId}>
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          <SelectItem value={ALL}>{copy.list.filterAll}</SelectItem>
          {LEASING_STATUSES.map((s) => (
            <SelectItem key={s} value={s}>
              {statusLabel(s, copy)}
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    </div>
  );
}
