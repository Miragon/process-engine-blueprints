import { parseEngineLinks } from "./engine-links";

/** App-wide constants. Ports and paths live in the README / AGENTS.md. */

/**
 * How often the detail page re-reads a non-terminal case. The engine advances asynchronously, so
 * invalidate-on-success usually re-reads a still-stale status; polling closes that gap. See the
 * "warum pollt die detailseite?" note in README.md.
 */
export const POLL_INTERVAL_MS = 2000;

/** Links to the engine's own UI (Cockpit, Operate, Tasklist, Temporal UI), set per backend in `VITE_ENGINE_LINKS`. */
export const ENGINE_LINKS = parseEngineLinks(import.meta.env.VITE_ENGINE_LINKS);
