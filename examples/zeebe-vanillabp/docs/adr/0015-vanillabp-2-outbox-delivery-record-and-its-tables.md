# 0015 — VanillaBP 2.0: its outbox and delivery record, and the tables they need

- **Status:** Accepted
- **Date:** 2026-12-02

## Context

The workflow aggregate, the `@WorkflowTask` classes and `ProcessService` bind the process to Camunda 8 through VanillaBP
([ADR-0002](0002-hexagonal-architecture-for-the-backend.md), [spike](../vanillabp-spike.md)). VanillaBP 1 sent every call to
the engine from memory after the commit: a failed send, or a service which died in between, lost the call. And a task which
the engine delivered twice, because the answer to the first delivery got lost, ran its handler twice, so every handler had to
guard itself.

VanillaBP 2.0 (issue #123) changes both. It writes each call to the BPMS as an entry of an *outbox* in the transaction which
stores the aggregate and sends it after the commit. It writes a *delivery record* in the transaction of each task handler and
answers a repeated delivery from that record. Both live in four tables of its own. It also builds its own Camunda client (the
Camunda Spring SDK leaves production), reads its configuration from `vanillabp.*` (a v1 key ends the start) and requires a job
lease on Camunda 8.10.

## Decision

We run the example on VanillaBP 2.0 (`vanillabp-bom` 2.0.0, SPI 2.0.0, the Camunda 8 adapter `2.0.0-8.10`, Camunda client
8.10.10, a cluster of 8.10.10 or later) and use its outbox and delivery record instead of building our own.

- **The outbox** carries what a request or a task starts in the cluster: the start of the process, the messages, the completion
  of a user task. An entry is sent at least once and in order per aggregate, retried with backoff, and blocked after 50 attempts
  or at once for a refusal which cannot change; blocked and waiting entries are visible in the table and in
  `vanillabp.outbox.*`. `attempt-frequency` is PT5S, because the default of 30 s suits an outage and not a developer who signs
  right after submitting.
- **The delivery record** (`VANILLABP_TASK_DELIVERY`, kept seven days) answers a repeated delivery without calling the handler.
  The idempotency guards of the services stay: they cover effects outside the transaction and what a record cannot know (two
  deliveries which overlap, the window of an upgrade).
- **The four tables belong to VanillaBP, the schema to Flyway.** We depend on `io.vanillabp:vanillabp-schema`, set
  `vanillabp.outbox.create-schema=false` and apply its SQL in a second Flyway run with a history table of its own,
  `flyway_schema_history_vanillabp`: one timeline per history table, so VanillaBP's `V2.0.0` does not clash with our `V2`, and
  each side upgrades alone. `VanillaBpSchemaConfiguration` hangs the run on Spring Boot's `FlywayMigrationStrategy`, so our
  migrations run first, VanillaBP's second, and both before the application uses the database
  ([ADR-0010](0010-flyway-for-database-migrations.md)). The tests on H2 keep Flyway off and let VanillaBP create the tables.
- **Configuration:** `job-lease: use`; neither tenants nor a prefix (`name-clash-avoidance: none`), because the dev cluster has no
  multi-tenancy (⚠ reconstructed, to be confirmed); the REST transport, VanillaBP's default (⚠ reconstructed, to be confirmed);
  a time-to-live of ten minutes for the three messages the process waits for (`contractSigned`, `handoverReported`,
  `applicationWithdrawn`), since the outbox can deliver one a moment before the process waits for it, and the default of an
  hour for the start message, whose time-to-live is also the cluster's window for recognising a second start of the same
  application (⚠ reconstructed, to be confirmed).
- **What survives an outage of the cluster is the start.** Signing, the handover report and the withdrawal first ask the
  cluster whether the process exists and fail at once; the two user-task completions fail at the commit. We do not map
  VanillaBP's new exceptions in the REST layer (⚠ reconstructed, to be confirmed): the election probe throws an
  `IllegalStateException`, which `GlobalExceptionConfiguration` answers with 404, and the completions answer 500. A domain
  exception for "the engine is not reachable", answered with 503, would close the gap and is not part of this decision.
- **`@WorkflowEnded`**, VanillaBP's hook for a process which has ended, is available and not used: the process has no
  end-of-process effect to hang on it.

## Consequences

- **Positive:** a customer who submits while the cluster does not answer is accepted, and the process starts when the cluster is
  back (`OutboxResilienceTest`); a delivered task runs its handler once (`TaskDeliveryTest`); what waits, what is blocked and
  what was deduplicated is in tables and metrics.
- **Negative / trade-offs:** every call to the cluster is asynchronous by one more hop, so tests and the Bruno suite wait for
  the effect ([ADR-0012](0012-polling-for-eventual-consistency-in-e2e-tests.md)); the application does not start without a
  cluster (it waits `startup-wait`, ten minutes) and `/actuator/health` shows DOWN while the cluster is gone
  ([ADR-0009](0009-actuator-probes-and-prometheus-metrics.md)); our database holds four more tables and a second Flyway
  history; the delivery log belongs to one cluster, so a new cluster next to an old log ends the start of the application on
  purpose, and both are reset together (`docker compose down -v`).
- **Negative, for Dependabot:** it does not read the Camunda minor at the end of the adapter's version (`2.0.0-8.10`), so a
  proposal may name another Camunda line, and the client, Camunda Process Test and the cluster image have to move with the
  adapter. The pull request of the monthly group is read for that. No `ignore` rule holds the line, because such rules are not
  cleaned up again.
- **Neutral:** a startup block lists what VanillaBP found. One notice stays on purpose: the BPMN location is configured for the
  Camunda 8 adapter, which is accurate because the models carry Zeebe extensions.

## Implementation notes

- A job which was activated with a lease and is completed late is refused by the cluster instead of overwriting a newer
  activation; `job-lease` is irreversible per job, so every cluster in use (dev stack, CI, tests) is 8.10.10 or later.
- The delivery id of a task is the job key. VanillaBP treats the same id for two different workflows as a sign of a reset
  cluster and refuses the delivery, so a test which plays the BPMS gives every delivery an id of its own.
