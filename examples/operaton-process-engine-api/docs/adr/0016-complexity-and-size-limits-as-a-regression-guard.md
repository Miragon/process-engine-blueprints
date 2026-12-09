# 0016 — Complexity and size limits as a regression guard

- **Status:** Accepted
- **Date:** 2026-12-09

## Context

More and more code in this repository is written by AI agents. Asked for a change, an agent tends to make the
method it touches longer and deeper rather than split it, and when a rule turns red it tends to weaken the rule
rather than the code. A review notices this late, if at all. The architecture tests
([ADR-0014](0014-architecture-tests-after-the-java-port.md)) guard which layer may use which; they say nothing about the size of
what is inside a layer.

When the limits below were introduced, every module already met them without a change, so they cost no cleanup.

## Decision

The build fails when a method grows too complex or too long:

| Limit | Checkstyle |
|---|---|
| Complexity per method | cyclomatic 10, NPath 200 |
| Lines per method, outside tests | 40 |
| Nesting | `if` 2, `for` 2, `try` 1 |
| Parameters | 7, JPA entities exempt |

The limits live in `checkstyle.xml` at the repository root. A limit changes only on purpose, in a reviewed pull request of its own; when one fires, the method is split.
Claude Code asks before it edits a guardrail file (an `ask` rule in `.claude/settings.json`), so a change by an
agent is visible rather than impossible.

## Consequences

- **Positive:** a method cannot quietly grow past a size a reader can hold in their head, and an agent gets that
  feedback from the build, before a review.
- **Negative / trade-offs:** the thresholds are a judgement. Now and then a method that reads well as it is gets
  split to satisfy them.
- **Neutral:** the agent instructions (`AGENTS.md`) name the limits and the rule: split the method, never raise a
  limit or suppress a finding without the user's decision.

## Implementation notes

- Checkstyle runs where it already ran for the source-structure rules, with `severity` error.
- The generated process API is excluded: it is fixed in the generator, not by hand.
