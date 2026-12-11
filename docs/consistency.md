# Engine and database: which example does what

Every example keeps the engine and its own database consistent in two directions (#29):

- **Worker → database.** The engine delivers a job or an external task at least once. A worker whose completion is
  lost after its work committed is delivered again, and must not repeat its work.
- **Use case → engine.** A use case that starts a process, sends a message or completes a user task must tell the
  engine exactly when its data commits: not when it rolls back, and not before a worker can read the data.

All examples share the guards of the domain: a status the application cannot leave answers 409, `OrderBikeService`
returns the stored order and gives the dealer the application id as an idempotency key, and `SendContractService`
issues no second contract. A duplicate notification mail is accepted. On top of that, each example uses the mechanism
its integration allows:

| Example | Repeated delivery of a worker | Engine commands of a use case |
|---|---|---|
| [`cibseven-embedded`](../examples/cibseven-embedded/README.md), [`operaton-embedded`](../examples/operaton-embedded/README.md), [`fluxnova-embedded`](../examples/fluxnova-embedded/README.md) | JavaDelegates run inside the engine's job transaction: the work and the completion commit together | The engine runs in the use case's transaction |
| [`cibseven-process-engine-api`](../examples/cibseven-process-engine-api/README.md), [`operaton-process-engine-api`](../examples/operaton-process-engine-api/README.md) | Workers are `@Transactional` and complete their task before the commit (`complete-tasks-before-commit`): the work and the completion commit together | The engine shares data source and transaction manager; commands run on the caller's thread, so no outbox |
| [`cibseven-remote`](../examples/cibseven-remote/README.md), [`operaton-remote`](../examples/operaton-remote/README.md) | Operation log of its own (`processed_operations`), checked by the services | Transactional outbox (namastack-outbox) over the engine REST API |
| [`zeebe-native`](../examples/zeebe-native/README.md) | Operation log of its own (`processed_operations`), checked by the services | Transactional outbox (namastack-outbox) with message ids |
| [`zeebe-process-engine-api`](../examples/zeebe-process-engine-api/README.md) | Idempotency registry of process-engine-worker (`task_log_entry_`) | Transactional outbox (namastack-outbox) over the process-engine-api, until the Camunda 8 adapter ships one |
| [`zeebe-vanillabp`](../examples/zeebe-vanillabp/README.md) | VanillaBP's delivery record | VanillaBP's outbox |
| [`temporal-native`](../examples/temporal-native/README.md) (beta) | Domain guards only | None: starts are idempotent by workflow id, signals set flags; the order against the commit is not solved |

Transactions belong to the service that implements a use case. `TransactionBoundaryArchitectureTest`, part of every
example's architecture tests, fails the build on `@Transactional` anywhere else, and the operation logs are checked
and written inside that transaction. The process-engine-api examples are the one exception: process-engine-worker
completes a task inside the worker's transaction only when the worker is `@Transactional`, so their workers are, and
their `ArchitectureTest` names the worker package. In `zeebe-process-engine-api` the workers are transactional for the
library's idempotency registry; the library ships no SQL for `task_log_entry_`, so `TaskLogEntrySchemaTest` compares
the table the library's entity needs with a snapshot.

The reasons are in each example's ADRs:

- embedded, through process-engine-api: cibseven-process-engine-api ADR-0016, operaton-process-engine-api ADR-0017
- remote C7: cibseven-remote ADR-0016 and ADR-0017, operaton-remote ADR-0017 and ADR-0018
- Zeebe: zeebe-native ADR-0016 and ADR-0017, zeebe-process-engine-api ADR-0017 and ADR-0018, zeebe-vanillabp ADR-0015
- Temporal: temporal-native ADR-0016

## What the mechanisms leave open

- **FAILED outbox records** hold back the later commands of their application until an operator repairs or deletes
  them. The read model does not show them; the log and the outbox metrics on `/actuator/prometheus` do.
- **Operation logs and registries grow or keep rows** for tasks whose completion never succeeded. Deleting rows older
  than the longest running process instance is left to the operators.
- **The Zeebe examples cannot recognise every repeated message.** `zeebe-native` sends a message id, which Zeebe
  recognises only while the first message is buffered; `zeebe-process-engine-api` sends none.
