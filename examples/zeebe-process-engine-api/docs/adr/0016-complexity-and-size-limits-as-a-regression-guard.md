# 0016 — Complexity and size limits as a regression guard

- **Status:** Accepted
- **Date:** 2026-12-09

## Context

More and more code in this repository is written by AI agents. Asked for a change, an agent tends to make the
method it touches longer and deeper rather than split it, and when a rule turns red it tends to weaken the rule
rather than the code. A review notices this late, if at all. The architecture tests
([ADR-0007](0007-two-architecture-test-tools-archunit-and-konsist.md)) guard which layer may use which; they say nothing about the size of
what is inside a layer.

When the limits below were introduced, every module already met them without a change, so they cost no cleanup.

## Decision

The build fails when a method grows too complex or too long:

| Limit | Kotlin: detekt | Java: Checkstyle |
|---|---|---|
| Complexity per method | cyclomatic 10, cognitive 10 | cyclomatic 10, NPath 200 |
| Lines per method, outside tests | 40 | 40 |
| Nesting | block depth 3 | `if` 2, `for` 2, `try` 1 |
| Parameters | 7 per function and constructor | 7, JPA entities exempt |

The limits live in `kotlin-gradle/config/detekt/detekt.yml` and `java-maven/config/checkstyle/checkstyle.xml`, and both files change together. A limit changes only on purpose, in a reviewed pull request of its own; when one fires, the method is split.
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

- detekt is applied once, in the root `build.gradle.kts`, to every Kotlin module, so a new module cannot go unanalysed. It runs in `check` on top of detekt's default rules; its `style` rules are off for now (turning them back on, closer to detekt's defaults, is the next step), and so are `SwallowedException` and `TooGenericExceptionCaught`, which the translation of domain exceptions into engine errors would trip.
- detekt 2 is still an alpha (`2.0.0-alpha.8`), built with Kotlin 2.5.0. It embeds its own Kotlin compiler, while the Spring dependency management pins the Kotlin libraries on its classpath to the project's Kotlin version, so a Kotlin update needs a detekt release built with the same version.
- Checkstyle runs where it already ran for the source-structure rules, with `severity` error.
- The generated process API is excluded: it is fixed in the generator, not by hand.
