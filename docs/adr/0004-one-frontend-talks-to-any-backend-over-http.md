# 0004 — One frontend talks to any backend over HTTP

- **Status:** Accepted
- **Date:** 2026-12-01

## Context

Only `fullstack-cibseven-embedded` has a UI, bound to CIB seven. The Zeebe, Temporal and other examples cannot be
shown through a UI, and a second frontend per engine would be twelve copies of the same React app.

The app code calls only `/api`, the REST contract every example exposes, and the contract is the same in all of
them (`npm run contract`). The coupling to one engine sat at the edges: the dev proxy, the links to the engine's own
UI and the end-to-end helpers that fire timers.

Options considered:

- **A frontend in every example.** Twelve copies to keep in step, for what is one app.
- **A shared module the examples build in** (a workspace, a git submodule). Breaks [ADR-0001](0001-one-repository-with-self-contained-examples.md):
  an example would no longer build on its own.
- **One frontend of its own that talks to any backend over HTTP.**

## Decision

The frontend is the module `examples/frontend-react`, with its own build, lockfile, CI, `AGENTS.md`, skills and ADRs.
It is marked `kind: frontend` in `blueprint.yaml`, which keeps it out of the README matrix and the starter catalog.
The backend URL (`BACKEND_URL`) and the links to the engine's UI (`VITE_ENGINE_LINKS`) are configuration. The only
thing it shares with the examples is the contract, as a committed copy checked by `npm run contract`.

## Consequences

- **Positive:** one UI to demo and compare every engine, one frontend to maintain.
- **Negative / trade-offs:** a contract change reaches the frontend in a second step, the copy of `openapi.json`.
- **Neutral:** nothing is shared at build time, so ADR-0001 still holds: an example builds without the frontend, the
  frontend builds without an example.
- **Neutral:** `fullstack-cibseven-embedded`, which this replaces, is gone. Its folder keeps a note that points to
  `frontend-react` and `cibseven-embedded`, because trainings link to the path; its backend was an older copy of
  `cibseven-embedded`.
