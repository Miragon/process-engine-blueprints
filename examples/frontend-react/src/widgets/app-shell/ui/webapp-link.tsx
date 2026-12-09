import { cn } from "@/shared/lib";

/** External link to the engine's own UI, flagged as opening a new tab. */
export function WebappLink({ href, label }: { href: string; label: string }) {
  return (
    <a
      href={href}
      target="_blank"
      rel="noreferrer"
      className={cn(
        "ml-2 inline-flex items-center gap-1.5 rounded-md border border-schwarz/10 px-3 py-2",
        "text-body text-schwarz/70 transition-colors hover:bg-grau hover:text-schwarz",
      )}
    >
      {label}
      <svg
        aria-hidden
        viewBox="0 0 24 24"
        width={14}
        height={14}
        fill="none"
        stroke="currentColor"
        strokeWidth={2}
        strokeLinecap="round"
        strokeLinejoin="round"
      >
        <path d="M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6" />
        <path d="M15 3h6v6" />
        <path d="M10 14 21 3" />
      </svg>
    </a>
  );
}
