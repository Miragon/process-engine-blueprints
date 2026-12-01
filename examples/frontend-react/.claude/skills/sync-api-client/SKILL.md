---
name: sync-api-client
description: Bring the frontend in step after a backend REST change. Copy the regenerated openapi.json of the examples into this module, run orval to regenerate the TanStack Query hooks / MSW handlers / zod schemas, fix the resulting TypeScript across the FSD slices, and leave api:check and the repository's contract check green. Use after the REST contract of the examples changed, when the frontend types are stale, api:check fails, or the user asks to "sync the api client" or "regenerate the client".
allowed-tools: Read, Write, Edit, Bash, Glob, Grep
---

# Skill: sync-api-client

Every example exposes the same REST contract, and the examples own it: each regenerates its
`openapi/openapi.json` from its controllers. This module keeps a committed copy in `openapi/openapi.json`
and builds its client from that copy, so the frontend needs no backend to build.

## The chain

`examples/<x>/openapi/openapi.json → openapi/openapi.json → orval → src/shared/api/generated/ → FSD slices`

## Instructions

### Step 1: Take over the contract

The contract changed in the examples first (skill `fan-out-change` at the repository root). Copy one of them:

```bash
cp ../cibseven-embedded/openapi/openapi.json openapi/openapi.json
```

From the repository root, `npm run contract` must stay green: it fails when this copy differs from the examples.
**Never hand-edit `openapi/openapi.json`.**

### Step 2: Regenerate the TypeScript client

```bash
npm run api:generate
```

orval regenerates `src/shared/api/generated/`: `endpoints.ts` (TanStack Query hooks and query keys, through the
`httpClient` mutator), the MSW handlers, the `model/` types and `zod.ts`. This tree is generated and committed:
never hand-edit it.

### Step 3: Fix the TypeScript across the FSD slices

Regeneration can rename a hook, change a model field or alter a request body. Find and fix every consumer,
respecting [ADR-0001](../../../docs/adr/0001-feature-sliced-design.md): only `entities/*/api` and `features/*/api`
import the generated client.

```bash
npm run typecheck
```

### Step 4: Verify

```bash
npm run api:check   # regenerates and fails on a diff
npm run verify      # format, eslint, steiger, knip, tsc, vitest
```
