# 0005 — Oxlint as the only linter

- **Status:** Accepted
- **Date:** 2026-12-18

## Context

The frontend linted with ESLint 10 and typescript-eslint. It had no React rules: nothing checked the rules of hooks,
effect dependencies or accessibility, and "one component per file" was a sentence in `AGENTS.md`. Under ESLint 10
the rule for it, `react/no-multi-comp`, is out of reach: `eslint-plugin-react` and `eslint-plugin-jsx-a11y` support
ESLint 9 at most, and a custom rule with `@eslint-react/kit` would be beta code of our own.

Oxlint ships the ESLint core, typescript-eslint, React, react-hooks (with the React Compiler checks) and jsx-a11y
rules natively. Run on this code, the converted configuration reports exactly what ESLint reported, catches every
planted mistake of the React rules, and flags several components per file only in the two places the guideline
already exempts. The measurements are in [the guardrails assessment](../guardrails-assessment.md).

## Decision

We lint with Oxlint only (`npm run lint` = `oxlint --deny-warnings`, configured in `.oxlintrc.json`):

- the `correctness` category plus the rules of ESLint's and typescript-eslint's `recommended` sets outside it;
- the FSD import restrictions and the size limits ([ADR-0004](0004-complexity-limits-as-a-regression-guard.md));
- the rules of hooks, effect dependencies, `set-state-in-effect`, `static-components`, the jsx-a11y rules,
  `no-danger` and `jsx-no-script-url`;
- `react/no-multi-comp`, off for `src/shared/ui/**` (compound primitives) and `src/app/routes/**` (route slots);
- `ban-ts-comment` including `@ts-expect-error`.

Oxlint honours inline disable comments and cannot be told to ignore them, so a vitest guard
(`shared/lib/no-lint-suppressions.test.ts`) fails on any of them. An exception is written into `.oxlintrc.json`, with
a comment that gives the reason.

## Consequences

- **Positive:** the React mistakes agents typically make are caught by `npm run verify`; one component per file is a
  check, not prose. Linting takes about 0.2 s instead of 1.6 s.
- **Negative / trade-offs:** ESLint's plugin ecosystem is reachable only through Oxlint's JS plugins, which are
  still alpha. ESLint's `no-useless-assignment` has no stable Oxlint counterpart; `no-undef` is covered by `tsc`.
- **Neutral:** typed lint rules stay off; they found nothing real in this code and Oxlint can add them later.
