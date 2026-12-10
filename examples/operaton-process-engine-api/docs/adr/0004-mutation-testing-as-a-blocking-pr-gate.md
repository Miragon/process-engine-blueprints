# 0004 — Mutation testing as a blocking PR gate on the changed domain classes, nightly on the whole domain

- **Status:** Accepted
- **Date:** 2026-08-20
- **Amended:** 2026-10-31 — moved from a blocking PR gate to a nightly gate on the domain, to shrink the pre-merge pipeline.
- **Amended:** 2026-12-10 — a pull request that changes domain classes is gated again, on exactly those classes; the
  nightly run over the whole domain stays.

## Context

Line coverage answers "was this line executed?", not "would a test notice if the code broke?". That
gap matters most for **AI-assisted tests**, which reliably chase coverage while writing weak assertions
(assert-not-null instead of assert-a-value). A blueprint that invites agents to generate tests needs a
gate that grades *assertion strength*, not just execution. Mutation testing is inherently slower than
unit tests, though, so the gate must stay a guardrail, not a tollbooth — it must not become the thing
that stalls merges.

## Decision

We run **PIT (pitest)** as a **gate** with `mutationThreshold = 80`, configured in
`service/app/pom.xml` (`pitest-maven`) and run via
`./mvnw -pl service/app test-compile pitest:mutationCoverage` (after a one-time
`./mvnw -DskipTests install` so the sibling architecture-test module resolves).

- **On a pull request it mutates exactly the domain classes the pull request adds or changes**, and a
  score below 80 blocks the merge. The pre-merge job `changed-domain` lists the changed source files under
  `domain/` against the target branch, takes the class of each file with its nested and companion classes,
  and passes them to the reusable workflow `.github/workflows/mutation*.yml` as `target-classes`. The 80
  applies to all of them together, as it does to the whole domain at night. A pull request that changes no domain class skips the job; a changed
  class without mutants (an exception, an enum) passes.
- **Every night it mutates the whole domain.** `.github/workflows/nightly*.yml` calls the same
  `mutation*.yml` without classes, so PIT runs the build's defaults, and the HTML report is uploaded as an
  artifact. It grades what a pull request does not touch: a test of an
  unchanged class that got weaker or was deleted, and the mutators of a newer PIT version.
- **It mutates the domain only** (`io.miragon.blueprint.domain.*`), the code that holds the rules.
  Adapters are mapping and wiring, which the unit, process and Bruno layers already exercise.
- The **kill-set** is the fast Mockito / `@WebMvcTest` / `@DataJpaTest` unit tests; the engine
  integration tests (`process.*`) and the ArchUnit tests (`architecture.*`) are excluded from the
  kill-set — they'd make every run slow and non-deterministic without adding mutation signal.

**Why 80 and not 100:** on the Kotlin codebase this repo was ported from, the ceiling was the compiler's
synthetic bytecode — *equivalent mutants* no test could kill. Plain Java emits almost none of that, so
the equivalent-mutant argument is largely gone. 80 is kept anyway: it preserves continuity of the gate
through the port (the bar never moved, so scores stay comparable), and the Java mutant population first
needs a few nightly full sweeps to establish a baseline. Raising the gate (e.g. to 90+) once those
sweeps show consistent headroom is the recorded follow-up.

**What a weak test looks like:** a test that asserts too few of a DTO's fields — PIT blanks the
unasserted ones (`return ""`) and every test stays green; and a test that exercises only one branch of a
boolean — the *"always return true"* mutant is then *equivalent* to the original. Both are fixed by
asserting **every** mapped field and **both** outcomes of each branch — one assertion per outcome, not
per method.

## Consequences

- **Positive:** AI-generated tests are graded on whether they'd catch a real fault; weak assertions
  surface as surviving mutants with per-mutant, inline feedback, in the pull request that brings them
  (report artifact `pitest-report-*`).
- **Negative / trade-offs:** a pull request that changes the domain waits for one PIT run, a minute or
  two for a few classes: PIT runs the whole kill-set once to measure coverage, however few classes it
  mutates. A pull request that only weakens a test passes and shows up the next night. Weak tests of adapters (an
  unasserted DTO field, one branch of a mapper) are not graded. A pull request touches few classes, so
  one surviving mutant moves the score by many points: a change to one small class fails on a single
  survivor. The threshold is capped below 100 by unavoidable JVM noise.
- **Neutral:** the threshold is deliberately conservative for the port; the gate-raise (90+) waits on
  the nightly sweeps, not on new tooling.

## Implementation notes

- The scope is set in the build file of the module that holds the domain (`targetClasses`), as the
  nightly scope. The pre-merge job overrides two properties: `pitest.targetClasses` (comma-separated
  globs) and `pitest.failWhenNoMutations=false`, with `-P` in Gradle and `-D` in Maven.
- Checkout, JDK, build tool, PIT and the report upload live only in `.github/workflows/mutation*.yml`.
- Every domain class reaches 80 on its own, so a pull request that changes a single class can pass. In
  Kotlin, a value class needs a test of its boxed getter, which only Java code and reflection call (see
  `EmailTest`).
