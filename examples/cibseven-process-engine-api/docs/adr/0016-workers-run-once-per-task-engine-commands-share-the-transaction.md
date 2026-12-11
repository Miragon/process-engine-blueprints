# 0016 — Workers run their work once per task; engine commands share the transaction

- **Status:** Accepted
- **Date:** 2026-12-10

## Context

The engine delivers an external task at least once. A `@ProcessEngineWorker` commits the work of its use case before
the library completes the task, so a completion that is lost (the service stops, the engine call fails after the
commit) leaves the task locked; once the lock or the retry timeout has passed it is delivered again, and the worker
runs its work a second time: a second mail, a second insurance policy, a second booking of the cancellation costs.

The examples whose engine runs outside the service's database send their engine commands through a transactional
outbox, because a use case and its command cannot share a transaction there. This example embeds CIB seven in the
service, which raises the question whether it needs one too.

## Decision

**The workers use the JPA idempotency registry of process-engine-worker** (0.9.0,
`process-engine-worker-spring-boot-idempotency-registry-jpa`).

- Before a `@Transactional` worker's transaction commits, the registry stores the worker's result under the task id
  in `task_log_entry_`. After the commit the library completes the task and removes the entry. A task delivered
  again finds its entry and is completed with the stored result, without running the worker.
- Every worker is `@Transactional` except `OrderBikeWorker`: the library runs a transactional worker in a
  `TransactionTemplate`, which rolls back on every exception, and would undo the alternative-bike flag that
  `OrderBikeService` keeps through the `bikeUnavailable` BPMN error (`noRollbackFor`, see
  `BikeUnavailableTransactionTest`). Without the annotation the registry still records its result, and
  `OrderBikeService` returns the stored order on a repeat.
- The workers are the one transaction outside the services. Everywhere else the service that implements a use case
  owns the transaction. The registry cannot follow it there: the library opens the transaction around reading the
  entry, calling the worker and writing the entry, so a transaction of the service alone would commit before the
  entry is written, and a crash in between would run the work again. `ArchitectureTest` names
  `..adapter.inbound.cibseven..` as a transactional package for this example only; `TransactionBoundary` fails the
  build on `@Transactional` anywhere else.
- Flyway owns `task_log_entry_` (`V1__init.sql`), matching the library's `TaskLogEntry` entity;
  `IdempotencyRegistryConfiguration` scans the library's entity and repository package. The library ships no SQL, so
  `TaskLogEntrySchemaTest` compares the Postgres DDL Hibernate derives from the entity with a snapshot: a library
  update that changes the entity fails the build until a migration carries the change and the snapshot is updated.

**The engine commands need no outbox.** The engine works on the service's data source and with its transaction
manager, and `EngineApiConfiguration` runs the commands of the process-engine-api on the caller's thread instead of
the adapter's default `ForkJoinPool`. A start or a message therefore joins the transaction of its use case, and a user
task completion runs on the caller's thread anyway. `EngineTransactionTest` checks both preconditions and that a
start rolled back with its transaction leaves no process instance.

## Consequences

- **Positive:** a lost completion repeats no side effect of the workers (`BikeLeasingProcessTest` loses the first
  completion of a task and checks that the use case ran once). A use case and its engine command commit or roll back
  together, without an outbox and without a second table.
- **Negative / trade-offs:** two deliveries of the same task at the same time can both pass the check; the second one
  fails on the primary key and rolls back, but its calls to other systems have happened. A worker whose engine
  command joins the use case's transaction also holds the engine's locks until the commit. Moving the engine out of
  the service (a remote engine) would need the outbox of the remote examples.
- **Neutral:** entries are removed when their task is completed (`removeTaskResultOnCompletion`, the default), so the
  table holds only tasks in flight.
