import { Check, Circle, Clock, X } from "lucide-react";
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

/** The off-ramp that ends the main path: a withdrawal still in progress (warning), or a terminal end (danger). */
export function OffRampStep({ label, withdrawn }: { label: string; withdrawn: boolean }) {
  return (
    <li className="flex items-center gap-3">
      <span
        className={cn(
          "flex size-6 items-center justify-center rounded-pill text-weiss",
          withdrawn ? "bg-warning" : "bg-danger",
        )}
      >
        {withdrawn ? <Clock size={16} strokeWidth={1.75} /> : <X size={16} strokeWidth={1.75} />}
      </span>
      <span className={cn("text-body font-medium", withdrawn ? "text-warning" : "text-danger")}>
        {label}
      </span>
    </li>
  );
}
