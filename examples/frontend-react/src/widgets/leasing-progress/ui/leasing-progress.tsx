import { useCopy, type Copy } from "@/shared/i18n";
import type { LeasingStatus } from "@/entities/leasing-application";
import { OffRampStep } from "./off-ramp-step";
import { ProgressStep } from "./progress-step";

/**
 * A BPMN-shaped step rail: eingegangen → bestellt → übergeben → aktiv, with abgelehnt/storniert as
 * off-ramps. The status is the milestone that has been *reached*, so the step for the current status
 * is a completed step (green check) and the *next* step is the in-progress one (blue). `HANDED_OVER`
 * is its own step (the bike is handed over and the case waits out the withdrawal period before it
 * goes `ACTIVE`), so once handed over its step turns green and "aktiv" becomes the pending step.
 * Named `leasing-progress`, never `process-view` — in this codebase "process" means the BPMN model,
 * and the FSD `processes` layer is banned.
 */
const ORDER: Record<LeasingStatus, number> = {
  RECEIVED: 0,
  ORDERED: 1,
  HANDED_OVER: 2,
  ACTIVE: 3,
  WITHDRAWN: -1,
  REJECTED: -1,
  CANCELLED: -1,
};

export function LeasingProgress({ status }: { status: LeasingStatus | string }) {
  const copy = useCopy();
  const mainSteps: { status: LeasingStatus; label: string }[] = [
    { status: "RECEIVED", label: copy.progress.received },
    { status: "ORDERED", label: copy.progress.ordered },
    { status: "HANDED_OVER", label: copy.progress.handedOver },
    { status: "ACTIVE", label: copy.progress.active },
  ];
  const current = ORDER[status as LeasingStatus] ?? 0;
  const withdrawn = status === "WITHDRAWN";
  const offRamp = withdrawn || status === "REJECTED" || status === "CANCELLED";

  return (
    <ol className="flex flex-col gap-3" aria-label={copy.progress.title}>
      {mainSteps.map((step, index) => (
        <ProgressStep
          key={step.status}
          label={step.label}
          done={!offRamp && index <= current}
          active={!offRamp && index === current + 1}
        />
      ))}
      {offRamp ? <OffRampStep label={offRampLabel(status, copy)} withdrawn={withdrawn} /> : null}
    </ol>
  );
}

function offRampLabel(status: LeasingStatus | string, copy: Copy): string {
  if (status === "WITHDRAWN") return copy.progress.withdrawn;
  if (status === "REJECTED") return copy.progress.rejected;
  return copy.progress.cancelled;
}
