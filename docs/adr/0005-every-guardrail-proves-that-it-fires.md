# 0005 — Every guardrail proves that it fires

- **Status:** Accepted
- **Date:** 2026-12-19

## Context

The examples are guarded by checks that agents get feedback from: lint rules, architecture tests (ArchUnit, Konsist),
detekt and Checkstyle rules, bpmnlint rules and small guard tests. A guardrail can stop working without anyone
noticing: a path pattern no longer matches after a move, a threshold is raised, an exception is widened, or a
dependency update changes what a rule reports. A guardrail that never fires looks the same in CI as one that holds.

Thoughtworks Technology Radar Vol. 35 (November 2026) calls checking this _harness quality evaluation_ (Assess): test
the deterministic guardrails themselves, the way the code is tested, and run that on every change. Until now each
guardrail was shown to fire once, by hand, in the pull request that added it.

## Decision

Every guardrail we configure or write has a proof that it fires, run with the normal tests:

- **A planted violation per rule:** a fixture that breaks exactly this rule, and a test that runs the real check on
  it and expects exactly this finding.
- **A clean fixture per exception:** where a rule exempts a path or a case, a fixture inside the exception that must
  stay clean, so a widened or lost exception shows up too.
- **The real configuration:** the proof runs the check with the project's own config, not a copy of the rule.

A new guardrail comes with its proof in the same pull request. Rules taken over unchanged from a tool's recommended
set need no proof of their own; the proof covers what we decided.

Where it stands:

- **`frontend-react`:** `src/app/lint-rules-fire.test.ts` lints `guardrails/fixtures/lint` with the real
  `.oxlintrc.json`, one fixture per configured Oxlint rule and exception; the colour guard and the lint suppression
  guard each run once on a fixture of their own.
- **Backends:** `service/common-architecture-tests/src/test` runs every rule of the shared ArchUnit suites on
  `fixture.hexagon`, a small service that holds a case of each exception and must stay clean, and on one
  `fixture.violation.<suite>` package, where a class of its own breaks each rule and must be named. The fixtures
  compile with the tests, so the suites take what counts as production code as a parameter (`productionCode`). The
  same module runs detekt (Kotlin) or Checkstyle and PMD (Java) with the real configuration over
  `config/<tool>/fixtures`: a fixture marks each finding it expects with `// expect: <rule>` on the line before, and
  the tool must report exactly those. Each example's own
  bpmn-to-code model rule is proven next to it on a model in the test resources, in the package of its test; the
  engine deploys only from `bpmn/` and `dmn/`, so it never sees the fixture. `.bpmnlintrc` only extends tool presets, so bpmnlint needs no proof.
- **Gaps the backends have no proof for yet:** detekt 2 runs the rules that need type resolution (LongParameterList
  among them) only in `detektMain`/`detektTest`, and `check` runs the plain `detekt` task, so they never fire; a
  follow-up moves `check` to type resolution. The compiler's warnings-as-errors, the process test coverage gate and the
  mutation threshold have no proof either.

## Consequences

- **Positive:** a change that weakens a guardrail, on purpose or not, fails a test and becomes visible in review.
  Agents get the same feedback loop for the harness as for the code.
- **Negative / trade-offs:** each guardrail costs one or two fixture files, and the fixtures must be kept out of the
  normal checks (they break the rules on purpose).
- **Neutral:** a fixture also documents its rule: it shows the smallest case the rule exists for.
