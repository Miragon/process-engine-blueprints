# 0017 — Job workers run their work once per job

- **Status:** Accepted
- **Date:** 2026-12-10

## Context

Zeebe delivers a job at least once. A `@ProcessEngineWorker` commits the work of its use case before the library
completes the job, so a completion that is lost (the service stops, the network drops, the job times out) hands the
same job out again, and the worker runs its work a second time: a second mail, a second insurance policy, a second
booking of the cancellation costs.

The `zeebe-native` example keeps an operation log of its own for this ("Job workers run their work once per
operation"). The process-engine-worker library brings the same guard since 0.9.0, as an idempotency registry next to its worker
invocation, so this example needs no code of its own for it.

## Decision

The service uses the JPA idempotency registry of process-engine-worker 0.9.0
(`process-engine-worker-spring-boot-idempotency-registry-jpa`).

- **What it stores.** Before a `@Transactional` worker's transaction commits, the registry stores the worker's result
  under the task id (the job key) in `task_log_entry_`. After the commit the library completes the job and removes
  the entry. A job delivered again finds its entry and is completed with the stored result, without running the
  worker.
- **Which workers.** Every worker is `@Transactional`, so the registry entry and the work of the use case commit
  together. `OrderBikeWorker` is the exception: the library runs a transactional worker in a `TransactionTemplate`,
  which rolls back on every exception, and would undo the alternative-bike flag that `OrderBikeService` keeps through
  the `bikeUnavailable` BPMN error (`noRollbackFor`). Without the annotation the registry still records its result,
  and `OrderBikeService` returns the stored order on a repeat.
- **Workers are the one transaction outside the services.** Everywhere else the service that implements a use case
  owns the transaction. The registry cannot follow it there: the library opens the transaction around reading the
  entry, calling the worker and writing the entry, so a transaction of the service alone would commit before the
  entry is written, and a crash in between would run the work again. `ArchitectureTest` names
  `..adapter.inbound.zeebe..` as a transactional package for this example only; `TransactionBoundary` fails the
  build on `@Transactional` anywhere else.
- **Schema.** Flyway owns `task_log_entry_` (`V1__init.sql`), matching the library's `TaskLogEntry` entity; the
  application scans the library's entity and repository package (`IdempotencyRegistryConfiguration`). The library
  ships no SQL, so `TaskLogEntrySchemaTest` compares the Postgres DDL Hibernate derives from the entity with a
  snapshot: a library update that changes the entity fails the build until a migration carries the change and the
  snapshot is updated. Hibernate's `validate` checks the migrated schema against the entity at start-up.
- **Library versions.** Worker 0.9.0 needs process-engine-api 1.8, so the Camunda 8 adapter moves to 2026.11.1. That
  adapter opens its job workers once the application has started, before the client of `@CamundaSpringProcessTest`
  exists; the process test switches the delivery to `custom` and opens the same `SubscribingServiceTaskDelivery`
  itself.

## Consequences

- **Positive:** a lost completion repeats no side effect of the workers. `BikeLeasingProcessTest` loses the first
  completion of a job and checks that the use case ran once.
- **Negative / trade-offs:** two deliveries of the same job at the same time can both pass the check; the second one
  fails on the primary key and rolls back, but its calls to other systems have happened. An entry whose completion
  never succeeds stays in `task_log_entry_`.
- **Neutral:** entries are removed when their job is completed (`removeTaskResultOnCompletion`, the default), so the
  table holds only jobs in flight.
