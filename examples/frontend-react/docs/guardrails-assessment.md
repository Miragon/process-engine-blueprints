# Guardrails for agent-written code: assessment

- **Status:** Accepted; decisions 1 to 6, 8, 10 to 12 and 16 are implemented
- **Date:** 2026-12-18
- **Issue:** #213

This document checks the frontend's guardrails as a set, against what people who write about AI-assisted development
recommend today. Every candidate was run on today's code before a decision was made. The rules themselves come in
separate pull requests: the cleanup first, then the rule. A decision that changes the toolchain gets an ADR in `docs/adr`.

## 1. Current practice

The sources agree on five points.

1. **Checks instead of prose.** A rule that must always hold belongs in a hook, a lint rule or a test. `AGENTS.md`
   holds guidelines and stays short, because long instruction files get ignored
   ([Claude Code best practices][cc-best]; [Radar 34: "agent instruction bloat", Caution][radar34];
   [Radar 35: "progressive context disclosure", Adopt][radar35]).
2. **Fast sensors during the session.** Linters, type checkers and structural tests are cheap enough to run after
   every change. They should report to the agent before a commit, and their messages should say how to fix the
   problem. Slow checks such as mutation testing belong in the pipeline
   ([Böckeler, "Harness engineering"][harness]; [Radar 34: "feedback sensors for coding agents", Trial][radar34];
   [Claude Code hooks][cc-hooks]).
3. **Agents weaken the rules.** If an agent may add `eslint-disable` or raise a threshold, it will. In Böckeler's
   field report on a TypeScript/React app, the agent "frequently decided to increase the cyclomatic complexity
   threshold". A ratchet against new suppressions and protected config files is part of the set
   ([Böckeler, "Maintainability sensors"][sensors]; [ESLint bulk suppressions][eslint-supp]).
4. **Coverage is not enough.** Agent-written tests tend to stay green without asserting much. Mutation testing finds
   this: Radar 35 moved it to Adopt, and in Böckeler's report a file with 100 % coverage still had 13 surviving
   mutants ([Radar: mutation testing][radar-mut]; [Meta ACH][meta-ach]; [Böckeler][sensors]).
5. **Accessibility is checked automatically.** Radar 34 moved axe-core to Adopt and ties it to agentic coding and
   the European Accessibility Act. Automated checks find only part of the WCAG violations
   ([Radar 34][radar34]; [Playwright accessibility testing][pw-a11y]).

The tools changed in the last year. ESLint 10 (February 2026) dropped eslintrc, and some plugins have not caught up:
`eslint-plugin-react` (the only one with `react/no-multi-comp`) and `eslint-plugin-jsx-a11y` still declare ESLint 9 at
most ([eslint-plugin-react #4018][react-4018]; [jsx-a11y #1075][a11y-1075]). Oxlint is stable, has type-aware linting
since July 2026 and ports the React, react-hooks (including the React Compiler rules) and jsx-a11y rules natively
([Oxlint 1.0][ox-1]; [type-aware linting][ox-typed]; [Oxlint plugins][ox-plugins]). `eslint-plugin-react-hooks` 7
puts the React Compiler checks, such as `set-state-in-effect`, `refs`, `purity` and `static-components`, into
`recommended` and supports ESLint 10 ([react.dev][react-hooks]).

## 2. Where we stand

### How it was measured

A copy of the example as of `acb4c5e9` (119 source files outside the generated client), each candidate added on
its own. Two kinds of runs:

- **On today's code:** how many findings, and which of them are real.
- **Red proof:** one file seeded with mistakes agents typically make: a missing effect dependency, a hook inside a
  condition, `setState` in an effect, a component defined during render, a second component in the file, an image
  without `alt`, a click handler on a `div`, a `javascript:` URL, `dangerouslySetInnerHTML`, an index as key.

Today's checks take about 10 s together (ESLint 1.6 s, steiger 1.0 s, knip 1.7 s, `tsc` 2.3 s, vitest 3.3 s), so
speed is not a reason to change tools.

| Candidate                                                               | Today's code                                                                                                                                           | Seeded mistakes caught                                              | Time   |
| ----------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------- | ------ |
| `eslint-plugin-react-hooks` 7.1.1 `recommended`                         | 0                                                                                                                                                      | effect deps, conditional hook, setState in effect, nested component | +1.4 s |
| `@eslint-react/eslint-plugin` 5.30.9 `recommended-typescript`           | 31: 26 `no-forward-ref` (React 19 migration hints), 5 more of the same kind                                                                            | the above plus script URL, `dangerouslySetInnerHTML`, index key     | +0.1 s |
| `eslint-plugin-jsx-a11y` 6.10.2 / fork `eslint-plugin-jsx-a11y-x` 0.2.1 | 2 `heading-has-content`: `CardTitle` and `AlertTitle` pass their content through a spread                                                              | missing `alt`, click on `div` (2 rules), invalid anchor             | ±0     |
| Oxlint 1.98: `react`, `react-hooks`, `jsx-a11y` rules                   | 21 `no-multi-comp`, all in `shared/ui` compound primitives and `app/routes/__root.tsx`; the same 2 headings; 1 index key                               | all ten, including the second component in the file                 | 0.4 s  |
| Biome 2.6.11 `recommended`                                              | 4 `noExplicitAny` and 3 `noNonNullAssertion` in tests, style hints                                                                                     | all except the second component and `setState` in an effect         | 0.02 s |
| typescript-eslint `recommendedTypeChecked` + `stylisticTypeChecked`     | 25: 8 `no-redundant-type-constituents` on the deliberate `LeasingStatus \| string`, 1 `no-misused-promises` on react-hook-form's `handleSubmit`, style | n/a                                                                 | +3.2 s |
| `eslint-plugin-sonarjs` 4.2.3                                           | 5 `assertions-in-tests` on E2E specs that assert in helpers, 1 nested ternary                                                                          | n/a                                                                 | +0.4 s |
| `eslint-plugin-react-refresh` 0.5.8                                     | 12, all route files (TanStack's `Route` export)                                                                                                        | n/a                                                                 | ±0     |
| `max-lines-per-function` 60 instead of 100                              | 0; the longest function has 51 lines                                                                                                                   | n/a                                                                 | ±0     |
| `reportUnusedDisableDirectives`                                         | 0; there is no `eslint-disable` or `@ts-…` comment outside generated files                                                                             | n/a                                                                 | ±0     |
| `tsc --noUncheckedIndexedAccess`                                        | 5, all in `e2e/`                                                                                                                                       | n/a                                                                 | ±0     |
| `tsc --exactOptionalPropertyTypes`                                      | 7, all `error={…?.message}` props of form fields                                                                                                       | n/a                                                                 | ±0     |
| dependency-cruiser 18.9.1, `no-circular`                                | 0 (907 modules)                                                                                                                                        | n/a                                                                 | 1 s    |
| axe-core 4.14 on the four pages, rendered in jsdom                      | 4: the `Select` trigger has no accessible name (critical, list and submit page), heading order (detail), empty table header (inbox)                    | n/a                                                                 | <1 s   |
| StrykerJS 10.2 on `status.ts`, `available-actions.ts`, `keys.ts` only   | score 86 %: 4 mutants survive, e.g. nothing tests that `HANDED_OVER` still offers "withdraw"                                                           | n/a                                                                 | 19 s   |

### Area by area

| Area                | What we use                                                              | What practice suggests                                               | Gap                                                                                                                                                      |
| ------------------- | ------------------------------------------------------------------------ | -------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Linting             | ESLint 10, typescript-eslint `recommended`, complexity and size limits   | the same base, plus React-specific rules                             | no rules of hooks and no React Compiler checks; length limit looser than the code needs                                                                  |
| Component structure | "one component per file" as prose in `AGENTS.md`                         | rules as checks                                                      | nothing checks it                                                                                                                                        |
| Architecture        | steiger, ESLint import restrictions, knip                                | dependency-cruiser, Sheriff or boundaries rules, dead-code scan      | none: steiger and the import rules cover layers and public APIs; no cycles today                                                                         |
| Types               | `tsc` with `strict`                                                      | strict plus index-access checks                                      | `noUncheckedIndexedAccess` is off                                                                                                                        |
| Tests               | vitest with MSW, tone and colour tests, Playwright E2E against an engine | mutation testing, accessibility tests                                | no mutation testing; test strength unknown                                                                                                               |
| Contracts           | `api:check` and the root `npm run contract`                              | contract or breaking-change checks                                   | none in the frontend; a breaking-change check (oasdiff) belongs to the backends                                                                          |
| Accessibility       | the green-text guard in vitest                                           | axe-core, a11y lint rules                                            | no a11y check; axe finds 4 issues today                                                                                                                  |
| Security            | Dependabot                                                               | no `dangerouslySetInnerHTML` or `javascript:` URLs, dependency audit | no lint rule; 0 uses today. Dependency audit is a repository-wide topic (#219)                                                                           |
| Agent feedback loop | `npm run verify` by hand or in CI; `ask` rules on three config files     | hooks after edits, suppression ratchet, protected configs            | no hook, so the agent sees a failure only if it runs the checks; no ratchet; `tsconfig.json` and `package.json` (which holds `verify`) are not protected |

## 3. Decisions

| #   | Area                                             | Decision    | What                                                                                                                                                                                                                                                                                         | Why                                                                                                                                                                                                                                                                                                                                                                                                                         |
| --- | ------------------------------------------------ | ----------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 1   | Linter base                                      | **Replace** | Oxlint instead of ESLint and typescript-eslint ([ADR-0005](adr/0005-oxlint-as-the-only-linter.md)).                                                                                                                                                                                          | Oxlint's migration of today's ESLint config reports the same nine findings on the same lines of a planted file and nothing on today's code, so nothing is lost. It brings what ESLint 10 lacks (decisions 2, 3) natively, in 0.2 s instead of 1.6 s. Given up: ESLint's `no-useless-assignment` and ESLint plugins outside Oxlint's alpha JS-plugin support. Biome misses the second component and `setState` in an effect. |
| 2   | Rules of hooks                                   | **Add**     | Oxlint's `rules-of-hooks`, `exhaustive-deps`, `set-state-in-effect` and `static-components`.                                                                                                                                                                                                 | They find nothing in today's code and catch all four planted hook mistakes, the same as `eslint-plugin-react-hooks` 7.                                                                                                                                                                                                                                                                                                      |
| 3   | One component per file, a11y lint, security lint | **Add**     | `react/no-multi-comp` (off for `src/shared/ui/**` and `src/app/routes/**`), the `jsx-a11y` rules of the `correctness` category, `react/no-danger`, `react/jsx-no-script-url`.                                                                                                                | `no-multi-comp` flags exactly the two documented exceptions and nothing else. `eslint-plugin-react` does not support ESLint 10; a rule with `@eslint-react/kit` is beta and its component detection would be ours to maintain; an agent hook alone would not run in CI. `prefer-tag-over-role` is off: it is not in jsx-a11y's recommended set, and its two findings are valid ARIA. Cleanup: the two headings.             |
| 4   | Function length                                  | **Change**  | `max-lines-per-function` from 100 to 60.                                                                                                                                                                                                                                                     | The longest function has 51 lines, so 60 needs no cleanup and keeps some room.                                                                                                                                                                                                                                                                                                                                              |
| 5   | Suppressions                                     | **Add**     | `ban-ts-comment` with `@ts-expect-error` banned too, and a vitest guard that fails on any lint disable comment. An exception goes into `.oxlintrc.json`, which is protected (decision 9).                                                                                                    | There are no suppressions today, so a ban needs no baseline file. Oxlint honours disable comments and has no switch like ESLint's `noInlineConfig`, so the guard is a test, in the style of the colour guard.                                                                                                                                                                                                               |
| 6   | Types                                            | **Add**     | `noUncheckedIndexedAccess`.                                                                                                                                                                                                                                                                  | Reading an array or record entry that may be missing is a mistake `strict` lets through. 5 places in `e2e/` to clean up first.                                                                                                                                                                                                                                                                                              |
|     |                                                  | **Drop**    | `exactOptionalPropertyTypes`, `erasableSyntaxOnly`.                                                                                                                                                                                                                                          | The 7 findings are form-field props where `undefined` is meant; the 2 are a parameter property in the HTTP client. Neither prevents a real mistake here.                                                                                                                                                                                                                                                                    |
| 7   | Typed linting, sonarjs, react-refresh            | **Drop**    | none of them now.                                                                                                                                                                                                                                                                            | Typed linting doubles lint time and finds no real mistake today, only a deliberate `\| string` and a known react-hook-form pattern. sonarjs is under a source-available license and its findings are false positives here. react-refresh guards dev-time hot reload only.                                                                                                                                                   |
| 8   | Architecture                                     | **Keep**    | steiger, the import restrictions (now in Oxlint), knip.                                                                                                                                                                                                                                      | No gap found. dependency-cruiser is the fallback if steiger (still beta) stalls.                                                                                                                                                                                                                                                                                                                                            |
| 9   | Agent feedback loop                              | **Add**     | A Claude Code `PostToolUse` hook on `Edit\|Write` that runs Oxlint on the edited `.ts`/`.tsx` file and returns findings with exit code 2; a `Stop` hook that runs `npm run verify` when the example changed. `ask` rules also for `tsconfig.json` and `package.json` (done with decision 1). | The agent gets feedback during the session, not only in CI ([Claude Code hooks][cc-hooks]). `verify` takes 10 s, so it fits a `Stop` hook. The scripts in `package.json` define the gate, so they need the same protection as the configs. As before, protected means "visible and deliberate", not impossible.                                                                                                             |
| 10  | `AGENTS.md`                                      | **Change**  | "One component per file" and the suppression rule move from prose to the list of lint rules (done with decision 1).                                                                                                                                                                          | Short instruction files backed by checks ([Radar 34][radar34]).                                                                                                                                                                                                                                                                                                                                                             |
| 11  | Accessibility tests                              | **Add**     | axe-core on every page, rendered with data in one vitest test (`app/accessibility.test.tsx`): WCAG 2.1 A and AA plus axe's best practices, colour contrast off because jsdom has no layout.                                                                                                  | It found 4 real issues in under a second and runs in `verify`, so the agent sees it. In Playwright it would need an engine. Cleanup first: the 4 findings.                                                                                                                                                                                                                                                                  |
| 12  | Mutation testing                                 | **Add**     | StrykerJS with the vitest runner (`npm run test:mutation`), nightly, on the `model` and `lib` segments, gate 80.                                                                                                                                                                             | A first run showed untested behaviour, so the tests are weaker than the coverage suggests. Nightly, not in the pull-request gate, and on the logic only, as PIT runs on the backends' domain. The `api` segments (the mutation hooks with their invalidation and toasts) are adapter wiring and scored 0 to 62 %: tests for them are a gap of their own, not part of this gate.                                             |
| 13  | Other test types                                 | **Drop**    | property-based tests, visual regression.                                                                                                                                                                                                                                                     | The logic works on small closed sets (seven statuses, an action matrix) that example tests cover completely. Screenshot baselines depend on OS and fonts ([Playwright][pw-visual]) and would mostly test the design system, which the CI-colour guard already covers.                                                                                                                                                       |
| 14  | Contracts                                        | **Keep**    | `api:check` and the root `npm run contract`.                                                                                                                                                                                                                                                 | The frontend consumes a committed copy of the contract; a breaking-change check belongs where the contract changes, in the backends (#219).                                                                                                                                                                                                                                                                                 |
| 15  | Formatting                                       | **Keep**    | Prettier.                                                                                                                                                                                                                                                                                    | Not a guardrail gap.                                                                                                                                                                                                                                                                                                                                                                                                        |
| 16  | Copy in components                               | **Add**     | `react/jsx-no-literals`: no plain text as JSX children or in `aria-label`, `aria-description`, `alt`, `label`, `placeholder` and `title`; tests exempt. Allowed: `*`, `·` and an empty `alt`.                                                                                                | `AGENTS.md` says components never hard-code copy, but nothing checked it. It found a German `aria-label` in the dialog's close button; a German default label in `Spinner` was fixed alongside. `noStrings` would also flag every `className`, so a string wrapped as `{"…"}` is not caught.                                                                                                                                |

### Order of the pull requests

Each one refers to this issue. Cleanup and rule may share a pull request when the cleanup is small.

1. Done: Oxlint replaces ESLint with the React, a11y and suppression rules and the 60-line limit, after the two
   headings were fixed (decisions 1 to 5, 10). TypeScript moved from 6 to 7 in the same change: `tsc`, knip and steiger each still report a planted mistake, and `api:check` and the Vite build pass unchanged.
2. Done: the 4 axe findings fixed, then `app/accessibility.test.tsx` (decision 11). It also runs axe's best-practice rules, because heading order and empty table headers are not WCAG-tagged in axe. The `Select` finding was a real bug: `Field` wired its label and error onto Radix's root, which renders no element.
3. Done: the 5 index accesses in `e2e/` now check the value before using it, then `noUncheckedIndexedAccess` (decision 6).
4. Done: `react/jsx-no-literals`, after the dialog and spinner labels moved into the copy (decision 16).
5. Done: tests for the surviving mutants (`model` and `lib` now at 100 %), then Stryker in `nightly.yml` (decision 12).
6. Claude Code hooks (decision 9).

## Sources

All fetched on 2026-12-18.

- Anthropic, [Best practices for Claude Code][cc-best] and [Automate actions with hooks][cc-hooks] (live docs, undated)
- Birgitta Böckeler, [Harness engineering][harness], martinfowler.com, 2026-04-02
- Birgitta Böckeler, [Maintainability sensors for coding agents][sensors], martinfowler.com, 2026-05-27
- Thoughtworks, [Technology Radar Vol. 34][radar34], 2026-04, and [Vol. 35][radar35], 2026-11;
  [Mutation testing][radar-mut]
- Meta, [Mutation-guided LLM-based test generation (ACH)][meta-ach], 2025-01-22
- ESLint, [Bulk suppressions][eslint-supp], 2025-04; [ESLint v10.0.0 released][eslint-10], 2026-02
- React, [eslint-plugin-react-hooks][react-hooks]
- Oxc, [Oxlint 1.0][ox-1], 2025-06-10; [Type-aware linting stable][ox-typed], 2026-07-22; [Plugins][ox-plugins]
- [eslint-plugin-react #4018][react-4018], [eslint-plugin-jsx-a11y #1075][a11y-1075] (ESLint 10 support, open)
- Playwright, [Accessibility testing][pw-a11y] and [Visual comparisons][pw-visual]

[cc-best]: https://code.claude.com/docs/en/best-practices
[cc-hooks]: https://code.claude.com/docs/en/hooks-guide
[harness]: https://martinfowler.com/articles/exploring-gen-ai/harness-engineering.html
[sensors]: https://martinfowler.com/articles/sensors-for-coding-agents.html
[radar34]: https://www.thoughtworks.com/content/dam/thoughtworks/documents/radar/2026/04/tr_technology_radar_vol_34_en.pdf
[radar35]: https://www.thoughtworks.com/content/dam/thoughtworks/documents/radar/2026/11/tr_technology_radar_vol_35_en.pdf
[radar-mut]: https://www.thoughtworks.com/radar/techniques/mutation-testing
[meta-ach]: https://arxiv.org/abs/2501.12862
[eslint-supp]: https://eslint.org/blog/2025/04/introducing-bulk-suppressions/
[eslint-10]: https://eslint.org/blog/2026/02/eslint-v10.0.0-released/
[react-hooks]: https://react.dev/reference/eslint-plugin-react-hooks
[ox-1]: https://oxc.rs/blog/2025-06-10-oxlint-stable
[ox-typed]: https://oxc.rs/blog/2026-07-22-type-aware-linting-stable
[ox-plugins]: https://oxc.rs/docs/guide/usage/linter/plugins.html
[react-4018]: https://github.com/jsx-eslint/eslint-plugin-react/issues/4018
[a11y-1075]: https://github.com/jsx-eslint/eslint-plugin-jsx-a11y/issues/1075
[pw-a11y]: https://playwright.dev/docs/accessibility-testing
[pw-visual]: https://playwright.dev/docs/test-snapshots
