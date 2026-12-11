# 0016 — Job workers run their work once per operation

- **Status:** Accepted
- **Date:** 2026-12-10

## Context

Zeebe delivers a job at least once. The service commits its transaction before the worker completes the job, so a
completion that is lost (the service stops, the network drops, the job times out) hands the same job out again, and
the worker runs its work a second time: a second mail, a second insurance policy, a second booking of the
cancellation costs.

The guards of the domain catch part of it: `OrderBikeService` returns the stored order, `SendContractService` issues
no second contract, withdraw and handover refuse a status they cannot leave. The other workers have nothing to
recognise a repeated delivery by.

The service that implements a use case owns its transaction and orchestrates the ports; a job worker only
translates the job into a use case call. The domain stays free of ports and of Spring.

## Decision

Every use case a job worker calls without output variables takes the operation as a parameter. Its service checks
`processed_operations` through the `ProcessedOperationRepository` port, runs the work and records the operation, all
in the service's transaction. A redelivered job finds its operation and is completed without running the work
again.

- The operation id is `OperationId.of(applicationId | orderId, elementId, elementInstanceKey)`. A redelivered job
  keeps its element instance key; a new execution of the task, such as the next reminder of the timer, gets a new
  one and runs again.
- `OrderBikeWorker` and `RequestCancellationWorker` set output variables, which the process needs on every delivery.
  They run without the log: `OrderBikeService` returns the stored order, and asking the dealer whether an order can
  be cancelled changes nothing at the dealer.
- The check is two lines in each service rather than a shared helper: the layer rules let a service depend on no
  other class of `application.service`, and a helper outside the layers would open a transaction the rules cannot
  see.
- Only the services open transactions; an architecture rule (`TransactionBoundary`) fails the build on
  `@Transactional` anywhere else.
- Only a failure of the use case fails a job. A completion that does not reach Zeebe is logged; the job times out and
  is delivered again.

## Consequences

- **Positive:** a lost completion repeats no side effect of the workers, and spends no retry.
- **Negative / trade-offs:** two deliveries of the same job at the same time can both pass the check; the second one
  then fails on the primary key and rolls back, but its calls to other systems have happened. These use cases differ
  from the examples whose engine shares the service's transaction, which need no operation.
- **Neutral:** `processed_operations` grows with every job. A row is not needed once its process instance has ended;
  delete rows older than the longest running process instance (a scheduled job or a database policy), which this
  example leaves to its operators.
