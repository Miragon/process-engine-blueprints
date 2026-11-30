# Which example do I need?

**The question:** which example fits my situation, and what does that choice cost?

All examples automate the same bike-leasing process with the same domain, REST API and test scenarios, so
you can compare them line by line. This page is the one place where they are compared: first the examples side
by side, then four questions that lead to one, then what each answer costs.

![Four questions lead to one example: which world, which fork, where the engine runs, which API](images/four-questions.svg)

There is no "best engine" at the end. The answers depend on your team, your existing systems and who will
operate the result. Statements with a tag like `[S2]` are backed by a [source](sources.md); *Opinion* marks
our assessment. New to the terms? Read [Architecture decisions](foundations/architecture-decisions.md) first.

## The examples side by side

Checked against `examples/*/blueprint.yaml` and the examples' build files on 2026-11-30.

| Example | Engine (version in the example) | Engine runs | Logic connects by | API | Languages | Status |
|---|---|---|---|---|---|---|
| [`cibseven-embedded`](../examples/cibseven-embedded/README.md) | CIB seven 2.2 | embedded | JavaDelegates | engine's own | Kotlin, Java | |
| [`cibseven-remote`](../examples/cibseven-remote/README.md) | CIB seven 2.2 | remote engine host | external tasks | engine's own | Kotlin, Java | |
| [`cibseven-process-engine-api`](../examples/cibseven-process-engine-api/README.md) | CIB seven 2.2 | embedded | process-engine-api workers | process-engine-api | Kotlin, Java | |
| [`fullstack-cibseven-embedded`](../examples/fullstack-cibseven-embedded/README.md) | CIB seven | embedded | JavaDelegates | engine's own | Kotlin, plus a React frontend | |
| [`operaton-embedded`](../examples/operaton-embedded/README.md) | Operaton 2.1 | embedded | JavaDelegates | engine's own | Kotlin, Java | |
| [`operaton-remote`](../examples/operaton-remote/README.md) | Operaton 2.1 | remote engine host | external tasks | engine's own | Kotlin, Java | |
| [`operaton-process-engine-api`](../examples/operaton-process-engine-api/README.md) | Operaton 2.2 | embedded | process-engine-api workers | process-engine-api | Java | |
| [`fluxnova-embedded`](../examples/fluxnova-embedded/README.md) | Fluxnova 3.0 | embedded | JavaDelegates | engine's own | Kotlin, Java | experimental |
| [`zeebe-native`](../examples/zeebe-native/README.md) | Camunda 8.10 | remote cluster | job workers | engine's own | Kotlin, Java | |
| [`zeebe-process-engine-api`](../examples/zeebe-process-engine-api/README.md) | Camunda 8.10 | remote cluster | process-engine-api workers | process-engine-api | Kotlin, Java | |
| [`zeebe-vanillabp`](../examples/zeebe-vanillabp/README.md) | Camunda 8.9 | remote cluster | VanillaBP | VanillaBP | Kotlin, Java | experimental |
| [`temporal-native`](../examples/temporal-native/README.md) | Temporal (Java SDK 1.40) | remote | workflows and activities in code, no BPMN | engine's own | Kotlin | experimental |

How to read the status:

- **Every example** calls itself a work in progress in its README, and each has its own pre-merge and nightly
  workflow in CI. A row in this table says the folder and its CI exist; it does not certify that the example is
  production-ready.
- **Experimental** examples (`experimental: true` in their `blueprint.yaml`) are spikes or betas. The
  [examples table in the README](../README.md#examples) leaves them out.
- The versions are what the example pins today, not the engine's latest release.

## 1. Camunda 7 world or Camunda 8 world?

- **Camunda 7 compatible** (BPMN with `camunda:` extensions, JavaDelegates or external tasks, Cockpit and
  Tasklist): continue with question 2.
- **Camunda 8 / Zeebe** (a cluster your code connects to, job workers, Operate and Tasklist `[S6]`):
  - [`zeebe-native`](../examples/zeebe-native/README.md) uses the Camunda Spring SDK directly.
  - [`zeebe-process-engine-api`](../examples/zeebe-process-engine-api/README.md) goes through the bpm-crafters
    process-engine-api.
  - [`zeebe-vanillabp`](../examples/zeebe-vanillabp/README.md) goes through VanillaBP (experimental).

What to know before you answer:

- The Camunda 7 Community Edition reached its end of life in October 2025; the Enterprise Edition is in
  long-term support until April 2030, with paid extended support after that `[S1]`. The forks in question 2
  continue that code base.
- Running Camunda 8 Self-Managed in production requires a paid licence since version 8.6 `[S5]`.
- A model does not move between the two worlds unchanged; see
  [Reading BPMN](foundations/reading-bpmn.md#a-model-is-not-the-whole-application).

## 2. Which Camunda 7 fork?

All three are open source under the Apache License 2.0 and continue the Camunda 7 engine. They differ in who
stands behind them:

| Engine | Who stands behind it | Examples |
|---|---|---|
| **CIB seven** | CIB software GmbH; besides the free community edition there are paid editions with long-term support `[S2]` | `cibseven-*`, `fullstack-cibseven-embedded` |
| **Operaton** | a community project that states it has no single-vendor control `[S3]` | `operaton-*` |
| **Fluxnova** | hosted and governed by FINOS, developed with several large banks `[S4]` | `fluxnova-embedded` (experimental) |

*Opinion:* choose by what your organisation needs from a vendor or a community (support contracts, governance,
release rhythm), and check the current state yourself: all three are young projects that move fast. The code
differences between the examples of two forks are small, which you can verify by comparing the folders.

## 3. Engine inside the service, or as its own process?

This is the **Setup** column in the [README](../README.md#examples):

- **Embedded:** the engine runs inside your Spring Boot service, next to Postgres. One deployable, service
  tasks as JavaDelegates. → `<engine>-embedded`
- **Remote:** a generic engine host runs the engine; your service owns the model and runs its logic as external
  tasks. Engine and service deploy and scale independently. → `<engine>-remote`

| | Embedded | Remote |
|---|---|---|
| You gain | one deployable; engine state and your data can commit in one transaction when both use the same data source `[S11]` | independent deployment and scaling; the engine can be upgraded or shared without rebuilding your service |
| You pay with | engine and service share a lifecycle: an engine upgrade is a service release, and the engine's load is your service's load | a network between engine and logic: retries, steps that can run twice and must be idempotent, more to secure and monitor |
| Keep in mind | "embedded" alone does not make calls to other systems atomic | not every remote call is eventually consistent, but none of them is part of your database transaction |

## 4. Talk to the engine directly, or through an abstraction?

- **Directly** with the engine's own API: `<engine>-embedded`, `<engine>-remote` or `zeebe-native`.
- **Through the bpm-crafters process-engine-api** `[S9]`: `<engine>-process-engine-api`.
- **Through VanillaBP** `[S10]`: `zeebe-vanillabp` (experimental).

An abstraction means less of your code names the engine. It does **not** make a later switch free: the model's
technical attributes, transaction behaviour, operations and the features the abstraction does not cover stay
engine-specific. Every example already keeps the engine out of the domain and the use cases with ports and
adapters, with or without an abstraction library.

## Three starting situations

*These are opinions: plausible first candidates to examine, not recommendations for your case.*

**One team, and process state must commit together with business data.** Start by examining an embedded
example (`cibseven-embedded`, `operaton-embedded`). Check that engine and business data really use the same
data source and transaction manager, and what you will need when a second team or independent scaling arrives.

**Several teams that deploy independently.** Start by examining a remote example (`cibseven-remote`,
`operaton-remote`) or a Zeebe example. Decide early who owns the engine, how workers authenticate, and how each
step stays correct when it runs twice.

**An existing system that is tightly coupled to an engine.** Understand the coupling and its risks first:
which engine APIs the code uses, what the models rely on. A fork or a new API does not remove coupling by
itself. Then compare your code with the example closest to it and the example you want to move towards.

<SelfCheck correct="A">

A team needs one local transaction across engine state and business data. It operates its application itself, and independent deployments are not required at the moment. Which option should it examine first?

- **A.** An embedded engine, configured so that engine and business data share one transaction.
- **B.** Always a central remote platform.
- **C.** Any engine behind an abstraction, because transactions no longer matter then.

<details>
<summary>Show the answer</summary>

**A, as a starting point and not as a universal recommendation.** Check the data source, the transaction
boundaries and what the team will need later for scaling and operations. B can be right under other conditions.
C does not solve the transaction question: an abstraction changes the API your code uses, not how the engine
commits. See the [embedded and remote table](#3-engine-inside-the-service-or-as-its-own-process) and the
[`cibseven-embedded`](../examples/cibseven-embedded/README.md) example.

</details>

</SelfCheck>

## And the UI?

[`fullstack-cibseven-embedded`](../examples/fullstack-cibseven-embedded/README.md) adds a React front office and
back office and the most complete agent tooling. It is the reference the other examples follow, in
Kotlin/Gradle only.

## Kotlin or Java?

Most examples come in both; the table above lists the exceptions. Pick **Kotlin + Gradle** when you are free to
choose, **Java + Maven** when that is your team's standard or you are in a training. Both run the same process
behind the same REST contract.

## Next steps

- [Walkthrough](walkthrough.md): one example from the model to a running case
- [FAQ](faq.md)
