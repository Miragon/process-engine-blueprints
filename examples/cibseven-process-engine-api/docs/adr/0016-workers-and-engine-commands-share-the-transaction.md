# 0016 — Workers and engine commands share the service's transaction

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

The engine delivers an external task at least once. By default process-engine-worker commits the work of a
`@ProcessEngineWorker` first and completes the task after the commit. A completion that is lost in between (the
service stops, the engine call fails) leaves the work committed and the task open; once the lock or the retry timeout
has passed it is delivered again, and the worker runs its work a second time: a second mail, a second insurance
policy, a second booking of the cancellation costs.

The examples whose engine runs outside the service's database cannot close that gap with a transaction:
zeebe-process-engine-api keeps the JPA idempotency registry of process-engine-worker, and they send their engine
commands through a transactional outbox. This example embeds CIB seven in the service, on the service's data source
and with its transaction manager, which raises the question whether it needs either.

## Decision

**A worker's work and the completion of its task share one transaction.**

- `dev.bpm-crafters.process-api.worker.complete-tasks-before-commit: true` (`application.yaml`). For a worker that
  is `@Transactional`, process-engine-worker opens a transaction around the worker and completes the task in it,
  before the commit. The embedded engine joins that transaction, so the work, the completion and the step of the
  process to its next wait state commit or roll back together. A completion that fails rolls the work back, the
  library reports the failure to the engine, and the task comes back with nothing of the first attempt committed.
  Without `@Transactional` the setting has no effect.
- Every worker is `@Transactional` except `OrderBikeWorker`. The library runs a transactional worker in a
  `TransactionTemplate`, which rolls back on every exception, the `BpmnErrorOccurred` that reports the
  `bikeUnavailable` error included. That would undo the alternative bike that `OrderBikeService` keeps on the
  application through the `BikeUnavailableException` (`noRollbackFor`); `BikeUnavailableTransactionTest` fails with
  it. So its task is completed after the order service has committed, and a completion lost after that commit
  delivers the task again: `OrderBikeService` then returns the order stored on the application instead of ordering a
  second bike.
- The workers are the one transaction outside the services. Everywhere else the service that implements a use case
  owns the transaction. The completion cannot join it there: the library sends the completion after the worker has
  returned, when a transaction of the service alone has already committed. `ArchitectureTest` names
  `..adapter.inbound.cibseven..` as a transactional package for this example only; `TransactionBoundary` fails the
  build on `@Transactional` anywhere else.
- No idempotency registry. Work that rolls back leaves no result to skip, so the registry of
  zeebe-process-engine-api would add a table without closing a gap.

**The engine commands need no outbox.** The engine works on the service's data source and with its transaction
manager, and `EngineApiConfiguration` runs the commands of the process-engine-api on the caller's thread instead of
the adapter's default `ForkJoinPool`. A start or a message therefore joins the transaction of its use case, and a user
task completion runs on the caller's thread anyway. `EngineTransactionTest` checks both preconditions and that a
start rolled back with its transaction leaves no process instance.

## Consequences

- **Positive:** a lost completion leaves no committed work behind (`BikeLeasingProcessTest` fails the first
  completion of a task and checks by state that the first attempt was rolled back and the second one committed). A use
  case and its engine command commit or roll back together, without an outbox, a registry or a table of their own.
- **Negative / trade-offs:** the engine's row locks (the external task, the execution) are held until the worker's
  transaction commits, and a slow worker holds them longer; that is fine at this load. Calls to other systems do not
  roll back: a delivery after a rollback sends the mail or calls the insurer again, as a `JavaDelegate` does in the
  embedded examples. `OrderBikeWorker` keeps the completion after the commit. Moving the engine out of the service (a
  remote engine) would need an outbox for the engine commands, as in the remote examples, and a guard against
  repeated work, such as the registry of zeebe-process-engine-api.
- **Neutral:** zeebe-process-engine-api keeps the library's default, the completion after the commit, and its
  registry, because Zeebe cannot join the service's transaction.
