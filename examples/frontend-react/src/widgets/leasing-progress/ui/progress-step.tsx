import { Check, Circle } from "lucide-react";
import { cn } from "@/shared/lib";

/** One milestone of the main path: done (green check), in progress (blue) or still ahead (grey). */
export function ProgressStep({
  label,
  done,
  active,
}: {
  label: string;
  done: boolean;
  active: boolean;
}) {
  return (
    <li className="flex items-center gap-3">
      <span
        className={cn(
          "flex size-6 items-center justify-center rounded-pill",
          done && "bg-success text-weiss",
          active && "bg-blau text-weiss",
          !done && !active && "bg-grau text-schwarz/40",
        )}
      >
        {done ? <Check size={16} strokeWidth={1.75} /> : <Circle size={16} strokeWidth={1.75} />}
      </span>
      <span className={cn("text-body", active ? "font-medium text-schwarz" : "text-schwarz/60")}>
        {label}
      </span>
    </li>
  );
}
