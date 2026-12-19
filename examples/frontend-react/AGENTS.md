# AGENTS.md

The React frontend of the MiraVelo bike-leasing process. One UI for the backend of every example: it talks to
`/api` only, so the engine behind it does not matter. Work in this folder as the project root; the repository's
root `AGENTS.md` has the rules for the monorepo.

## Pointing it at a backend

| Setting             | Meaning                                                                                   | Default                 |
| ------------------- | ----------------------------------------------------------------------------------------- | ----------------------- |
| `BACKEND_URL`       | where the dev server forwards `/api` and `/v3/api-docs` (the container: where nginx does) | `http://localhost:8101` |
| `VITE_ENGINE_LINKS` | JSON list of `{label, href}` shown in the header: Cockpit, Operate, Tasklist, Temporal UI | none                    |

Set them in the shell or in `.env.local` (see `.env.example`). Every example's README names its backend port.
Switching the engine is changing these two values: nothing else in the app knows about it.

## Stack

React 19 · TypeScript 7 · TanStack Router (file routes) + Query · Tailwind v4 (`@theme`, CSS-first) ·
radix-ui + cva shadcn-style primitives · react-hook-form + zod · orval-generated client · vitest + MSW ·
Playwright · Oxlint. npm only, every version pinned exact (`.npmrc` `save-exact=true`), Node ≥22.12. npm installs no
version younger than 7 days (`min-release-age`) and runs a dependency's install script only if `package.json`
`allowScripts` names it: when `npm ci` stops on a new one, that is the user's decision (approve or deny).

## Feature-Sliced Design — enforced

Layers, strictly downward: `app → pages → widgets → features → entities → shared`. Every slice has a
public `index.ts`; import other slices only through it. Segments within a slice: `ui model api lib
config`.

- **`src/processes/` is banned** — "process" means the BPMN model here. The step rail is
  `widgets/leasing-progress`, never `process-view`.
- **entities own reads, features own writes** (one mutation + one invalidation each); widgets compose
  features; pages compose widgets; routes (`app/routes/`) hand plain props to router-free pages.
- **Only `entities/*/api` and `features/*/api` may import `@/shared/api/generated`.** Everything else
  goes through a slice's public API.

Enforced by: `steiger` (`npm run lint:fsd`, `--fail-on-warnings`), Oxlint `no-restricted-imports`
(processes ban, generated-client restriction, no deep cross-slice), and `knip` (`npm run
lint:deadcode`). Disabled steiger rules are documented with reasons in `steiger.config.ts`.

## Lint rules

Oxlint (`npm run lint`, `.oxlintrc.json`) is the only linter ([ADR-0005](docs/adr/0005-oxlint-as-the-only-linter.md)).
Besides the import rules it checks:

- **Size:** complexity (10), nesting depth (3), parameters (3), lines per function (60, tests exempt)
  ([ADR-0004](docs/adr/0004-complexity-limits-as-a-regression-guard.md)). When a limit fires, split the component
  or function.
- **React:** the rules of hooks, effect dependencies, the React Compiler checks (`set-state-in-effect`,
  `static-components`), the `jsx-a11y` rules, no `dangerouslySetInnerHTML` and no `javascript:` URLs.
- **No hard-coded copy** (`react/jsx-no-literals`): no plain text as JSX children or in `aria-label`, `alt`,
  `label`, `placeholder` or `title`; it comes from `useCopy()`. A string wrapped as `{"…"}` slips through, so don't.
- **No import cycles** (`import/no-cycle`), also not inside a slice.
- **Promises are handled** (type-aware, through `oxlint-tsgolint`): no forgotten `await`, no `async` function where a
  `void` callback is expected (wrap it: `onSubmit={(event) => void onSubmit(event)}`), no `await` on a non-promise.
- **Tests that test** (`vitest/*`, tests only): every test asserts, with no `if` around it, none is `.only` or
  `.skip`, and a mock has a type (`vi.fn<() => void>()`). Logic a check needs goes into a named helper. Vitest also
  fails a test that ran no assertion at all (`expect.requireAssertions`).
- **One component per file** (`react/no-multi-comp`), named after it: `OffRampStep` lives in `off-ramp-step.tsx`.
  A helper component gets its own file next to the component that uses it. Exceptions: the compound primitives in
  `shared/ui` (`Card`, `CardHeader`, …) and the route files in `app/routes`.

Never raise a limit, add a disable comment or `@ts-expect-error`, or weaken a rule to get green: a vitest guard
fails on any disable comment, Oxlint bans the TypeScript directives, and an exception belongs in `.oxlintrc.json`.
Every rule we configured has a fixture in `guardrails/fixtures` that must break it, checked by
`app/lint-rules-fire.test.ts` ([repository ADR-0005](../../docs/adr/0005-every-guardrail-proves-that-it-fires.md)): a new
rule or exception gets its fixture in the same change. Changing that is the user's decision: Claude Code asks before it edits `.oxlintrc.json`, `steiger.config.ts`,
`knip.json`, `tsconfig.json` or `package.json`, and in a pull request the `guardrails` job of `pre-merge.yml` puts a
warning on every changed guardrail file, so the reason belongs in the description.

## The generated client

`src/shared/api/generated/` is generated by orval from `openapi/openapi.json` and **committed**
(lint/knip/steiger-ignored). `openapi/openapi.json` is a copy of the contract every example exposes; the
repository's `npm run contract` fails when it differs. After a contract change run the `sync-api-client` skill,
or: copy the file, `npm run api:generate`, fix TypeScript; `npm run api:check` must be clean. Requests go through the hand-written `shared/api/http-client.ts` mutator.

## Design system

Tokens live in one `@theme` block in `src/app/styles/theme.css` (canonical Miragon CI). Use the named
type utilities (`text-h1`…`text-klein`) and the palette (`blau`, `gruen`, semantic `success`/
`warning`/`danger`/`info`) — no arbitrary values. **Green is accent-only** (fails AA as text); a
vitest guard (`shared/ui/ci-guard.test.ts`) fails the build if `text-gruen` appears in a `.tsx`.
Icons: Lucide, `strokeWidth={1.75}`.

**Accessibility is checked.** `app/accessibility.test.tsx` renders every page with data and runs axe-core (WCAG 2.1
A/AA and axe's best practices); a new page gets a case there. A form control goes into a `Field`, which names it and
links its error: `Select` hands those attributes on to its trigger. Headings go down one level at a time: a page has
one `h1`, `CardTitle` and `EmptyState` are `h2`.

## State, forms, copy

- **Eventual consistency is the point.** Actions return 202 and the engine advances asynchronously,
  so the detail page polls at 2s while non-terminal and stops on `ACTIVE|REJECTED|CANCELLED`
  (`isTerminal`). Don't "fix" this away — it's the BPMN lesson.
- **Query keys** come from orval; `entities/leasing-application/api/keys.ts` adds the `all`
  invalidation prefix (unit-tested).
- **Forms** are react-hook-form + `zodResolver(SubmitLeasingRequestBody)` reusing the generated
  schema. The submit form must **not** validate `age>=18` or `income>=1500` — those are DMN decisions.
- **Copy** lives in the frozen `shared/i18n/de.ts`; components never hard-code German (checked by Oxlint, see above). The tone is a
  fitness function (`de.tone.test.ts`): lowercase starts, no "Sie", proper umlauts, no em-dashes.
- **A page that throws** shows `pages/route-error` instead of a blank app: it is the router's
  `defaultErrorComponent` (`app/route-error.tsx`), tested in `app/route-error.test.tsx`.
- **No auth.** The two seams for a fork that adds it: `app/providers` (route guards) and
  `shared/api/http-client.ts` (header injection).

## Commands

`npm run verify` runs `format:check → lint → lint:fsd → lint:deadcode → typecheck → test`. In Claude Code two hooks
run the checks for you: after every edit of a `.ts`/`.tsx` file Oxlint lints it (`.claude/hooks/lint-edited-file.sh`),
and before Claude finishes with changed files `npm run verify` runs (`.claude/hooks/verify-before-stop.sh`); a red
result goes back to Claude, a second stop in the same turn is let through. Other
scripts: `dev build size typecheck test test:mutation api:generate api:check e2e`. `size` checks the built bundle
against its budget in `.size-limit.json` (brotli: 200 kB JavaScript, 6.5 kB CSS); run it after `build`. When it fails,
find what grew the bundle instead of raising the limit: that is the user's decision. `test:mutation` runs StrykerJS on the
`model`, `lib` and `api` segments (gate 80; nightly over all of them, about three minutes, and in a pull request over the
files it changes); a surviving mutant means a test is missing.
e2e specs are in `e2e/`; they drive the real app against a running backend.

## E2E against an engine

What the UI cannot drive (14-day timers, waiting for the engine to reach a state) goes through `e2e/engines/`: the
`Engine` interface, one implementation per engine family, chosen with `ENGINE_FAMILY`.

| `ENGINE_FAMILY`         | Engines                       | Talks to                                                                            | `ENGINE_URL` default                |
| ----------------------- | ----------------------------- | ----------------------------------------------------------------------------------- | ----------------------------------- |
| `engine-rest` (default) | CIB seven, Operaton, Fluxnova | `/engine-rest` of the backend                                                       | `http://localhost:8101/engine-rest` |
| `zeebe`                 | Camunda 8 (Zeebe)             | the Orchestration Cluster REST API, `PUT /v2/clock` to pin the clock past the timer | `http://localhost:8209/v2`          |

Zeebe needs the controlled clock (`ZEEBE_CLOCK_CONTROLLED=true`, set in the Zeebe stacks). Pinning moves the clock
of the whole cluster, so the tests run in one worker. 8.10 has no way to add time to a running clock, and resetting
it backwards leaves the broker's schedulers (exporter flush) waiting in the future, so the helper only moves it
forward and re-pins it every second to keep it ticking. The clock stays ahead after a run, and the offset is kept
in a file in the temp folder so the next run on the same stack continues from it: recreate the stack
(`docker compose down -v`) to get a real clock back. Temporal is not
covered yet. The nightly workflow runs one example per family, in a random file order (`--shuffle`, seeded with the run id: replay a
failing order with `npm run e2e -- --shuffle <run id>`); locally start a backend and run
`ENGINE_FAMILY=zeebe npm run e2e`.
