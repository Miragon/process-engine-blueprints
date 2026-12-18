# 0004 — Complexity and size limits as a regression guard

- **Status:** Accepted
- **Date:** 2026-12-18

## Context

More and more code in this repository is written by AI agents. Asked for a change, an agent tends to grow the
component or function it touches rather than split it, and when a rule turns red it tends to weaken the rule rather
than the code. steiger and the import rules ([ADR-0001](0001-feature-sliced-design.md)) guard which slice may use
which; they say nothing about the size of what is inside a slice.

The code met the limits when they were introduced. The longest function has 51 lines.

## Decision

Oxlint ([ADR-0005](0005-oxlint-as-the-only-linter.md)) fails on every `.ts`/`.tsx` file with a cyclomatic
`complexity` above 10, a `max-depth` above 3, more than 3 parameters (`max-params`) or more than 60 lines per
function (`max-lines-per-function`, blank and comment lines not counted, tests exempt), set in `.oxlintrc.json`. The
length counts JSX. A limit changes only on purpose, in a reviewed pull request of its own; when one fires, the
component or function is split. Claude Code asks before it edits `.oxlintrc.json`, `steiger.config.ts`, `knip.json`,
`tsconfig.json` or `package.json` (an `ask` rule in `.claude/settings.json`), so a change by an agent is visible
rather than impossible.

## Consequences

- **Positive:** a component cannot quietly grow past a size a reader can hold in their head, and an agent gets that
  feedback from `npm run lint`, before a review.
- **Negative / trade-offs:** JSX conditionals count towards `complexity`, so a component with several optional
  parts reaches the limit sooner than plain code; it is split into smaller components.
- **Neutral:** `AGENTS.md` names the limits and the rule: split, never raise a limit or add a disable comment
  without the user's decision. The backends enforce the same idea with detekt and Checkstyle.
