# 0002 — The REST contract is a committed copy

- **Status:** Accepted
- **Date:** 2026-12-01

## Context

The typed client (hooks, MSW handlers, zod schemas) is generated from the OpenAPI contract the backends expose. The
frontend must build without a running backend and without the build of any example, and it must work with the
backend of every example, which all expose the same contract.

## Decision

`openapi/openapi.json` is a copy of the contract, committed in this module. `npm run api:generate` builds
`src/shared/api/generated/` from it, and `npm run api:check` fails when the committed client is stale. The
repository's `npm run contract` fails when the copy differs from the contract of any example. The copy is taken over
by hand (skill `sync-api-client`), never edited.

## Consequences

- **Positive:** the build needs only Node; a drifting backend or frontend fails CI.
- **Negative / trade-offs:** a contract change takes one more step, the copy.
