# Documentation

Deeper context that the [README](../README.md) deliberately leaves out — the *why* behind the repo's
shape. This folder holds the **Architecture Decision Records** (the decisions) and the **diagrams**.

An ADR captures a **decision** — dated, numbered, and effectively immutable once accepted (a reversal
gets a new ADR, not an edit). Procedures are not decisions, so they live elsewhere: setup, the ports,
the dev loop and the smoke test in the root [README](../README.md)'s *Run it* section. Where a
procedure has a decision behind it, that reasoning is in the relevant ADR's own Decision section (e.g.
the contract flow in ADR-0003, the mutation gate in ADR-0004).

## Architecture Decision Records

Each non-obvious decision is recorded as an ADR in [`adr/`](adr/), in a MADR/Nygard-lite format
(Status · Context · Decision · Consequences). They are numbered from 0001, never renumbered, and
copied from [`adr/0000-adr-template.md`](adr/0000-adr-template.md).

| ADR | Decision |
|---|---|
| [0001](adr/0001-record-architecture-decisions.md) | Record architecture decisions (one Markdown file per decision). |
| [0002](adr/0002-hexagonal-architecture-for-the-backend.md) | Hexagonal architecture for the backend, machine-enforced by ArchUnit + Konsist. |
| [0003](adr/0003-openapi-as-the-checked-in-contract.md) | OpenAPI as the checked-in, drift-gated contract for any API consumer. |
| [0004](adr/0004-mutation-testing-as-a-blocking-pr-gate.md) | Mutation testing as a PR gate on the changed domain classes, nightly on the whole domain. |
| [0005](adr/0005-agents-md-as-the-single-source.md) | `AGENTS.md` as the single source of agent instructions. |
| [0006](adr/0006-fixed-ports-for-v1-portless-as-the-upgrade.md) | Fixed ports for v1, portless as the upgrade path. |
| [0007](adr/0007-two-architecture-test-tools-archunit-and-konsist.md) | Two architecture-test tools: ArchUnit (bytecode) and Konsist (source). |
| [0008](adr/0008-track-the-latest-major-versions.md) | Deliberately track the latest major versions across the stack. |
| [0009](adr/0009-actuator-probes-and-prometheus-metrics.md) | Actuator health/liveness/readiness probes and Prometheus metrics, exposed out of the box. |
| [0010](adr/0010-flyway-for-database-migrations.md) | Flyway for versioned schema migrations; Hibernate switches to `validate`. |
| [0011](adr/0011-build-and-deployment-approach.md) | Build & deployment: `bootBuildImage` OCI image via buildpacks. |
| [0012](adr/0012-polling-for-eventual-consistency-in-e2e-tests.md) | Poll for eventual consistency in end-to-end tests instead of sleeping. |
| [0013](adr/0013-two-stack-variants-side-by-side-on-main.md) | Kotlin + Gradle (recommended) and Java + Maven side by side on `main`, each self-contained. |
| [0014](adr/0014-user-tasks-without-forms.md) | User tasks without forms, completed through domain endpoints; other form types in process-engine-recipes. |
| [0015](adr/0015-vanillabp-2-outbox-delivery-record-and-its-tables.md) | VanillaBP 2.0: its outbox and delivery record, and the tables they need; Flyway applies their schema. |
| [0016](adr/0016-what-the-engine-sees-of-the-workflow-aggregate.md) | What the engine sees of the workflow aggregate: named values only, and the concurrency review. |
| [0017](adr/0017-process-tests-start-their-own-camunda-cluster.md) | Process tests start their own Camunda cluster before the context, and never reset its clock. |
| [0018](adr/0018-complexity-and-size-limits-as-a-regression-guard.md) | Complexity and size limits (detekt, Checkstyle) fail the build: a regression guard, changed only on purpose. |

## Spikes

- [`vanillabp-spike.md`](vanillabp-spike.md) — the VanillaBP rebuild on the branch
  `experiment/vanillabp`: what changed, what it cost, and how it compares to the plain integration
  and the process-engine-api. A closing section records what VanillaBP 2.0 resolved of its limitations.

## Diagrams

- [`assets/bike-leasing.png`](assets/bike-leasing.png) — the BPMN process at a glance.
