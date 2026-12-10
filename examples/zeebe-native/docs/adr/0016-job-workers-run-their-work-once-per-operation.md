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

The use cases are shared with the examples whose engine runs in the same transaction, so their signatures stay as
they are. The layer rules allow an inbound adapter exactly one inbound port and no application service.

## Decision

Every job worker whose work has no output variables wraps its use case call in
`IdempotentOperationExecutor.runOnce(operationId) { … }`. The executor checks `processed_operations` for the
operation, runs the work and records the operation, in one transaction that the use case joins. A redelivered job
finds its operation and is completed without running the work again.

- The operation id is `OperationId.of(applicationId | orderId, elementId, elementInstanceKey)`. A redelivered job
  keeps its element instance key; a new execution of the task, such as the next reminder of the timer, gets a new
  one and runs again.
- `OrderBikeWorker` and `RequestCancellationWorker` set output variables, which the process needs on every delivery.
  They run without the log: `OrderBikeService` returns the stored order, and asking the dealer whether an order can
  be cancelled changes nothing at the dealer.
- The executor lives in the root package next to the application class, outside the hexagonal layers: it needs an
  outbound port, which an inbound adapter may not use.
- Only a failure of the use case fails a job. A completion that does not reach Zeebe is logged; the job times out and
  is delivered again.

## Consequences

- **Positive:** a lost completion repeats no side effect of the workers, and spends no retry.
- **Negative / trade-offs:** two deliveries of the same job at the same time can both pass the check; the second one
  then fails on the primary key and rolls back, but its calls to other systems have happened. The executor is a
  component outside the layers, and the architecture tests do not check it.
- **Neutral:** `processed_operations` grows with every job. A row is not needed once its process instance has ended;
  delete rows older than the longest running process instance (a scheduled job or a database policy), which this
  example leaves to its operators.
