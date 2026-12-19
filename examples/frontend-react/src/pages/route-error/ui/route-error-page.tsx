import { RotateCcw } from "lucide-react";
import { Button } from "@/shared/ui";
import { useCopy } from "@/shared/i18n";
import chainOff from "./chain-off.svg";

/** Shown in place of a page that threw while rendering. Router-free: the route hands in both actions. */
export function RouteErrorPage({ onReload, onHome }: { onReload: () => void; onHome: () => void }) {
  const copy = useCopy();
  return (
    <div className="flex flex-col items-center gap-3 py-16 text-center">
      <img src={chainOff} alt="" width={380} height={236} />
      <h1 className="mt-3 text-h3 text-schwarz">{copy.routeError.title}</h1>
      <p className="max-w-xl text-lead text-schwarz/60">{copy.routeError.subtitle}</p>
      <div className="mt-3 flex gap-3">
        <Button onClick={onReload}>
          <RotateCcw className="size-4" strokeWidth={1.75} aria-hidden="true" />
          {copy.routeError.reload}
        </Button>
        <Button variant="secondary" onClick={onHome}>
          {copy.routeError.home}
        </Button>
      </div>
    </div>
  );
}
