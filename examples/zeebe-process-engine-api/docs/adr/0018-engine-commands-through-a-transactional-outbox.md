# 0018 — Engine commands go through a transactional outbox

- **Status:** Accepted
- **Date:** 2026-12-10

## Context

Zeebe runs outside the service's database, so a use case and the engine command it sends cannot share a
transaction. Before this decision `LeasingProcessAdapter` called the process-engine-api inside the transaction of the
use case:

- A use case that rolled back after the call had still started the process, published the message or completed
  the user task.
- The engine moved on before the commit. Selecting an alternative bike saves the bike and completes the
  clarification in one transaction; the worker the completion woke up could read the portfolio before the bike
  was committed.
- A call that failed after Zeebe had taken it failed the request, and the client's retry sent the command twice.

The process-engine-api has no outbox of its own yet. The Camunda 8 adapter tracks one for the service task
completion in [bpm-crafters/process-engine-adapters-camunda-8#152](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/issues/152).

## Decision

The engine commands go through a transactional outbox, with
[namastack-outbox](https://github.com/namastack/namastack-outbox) (JDBC starter 2.0.0), as in the `zeebe-native` example.

- **Transaction boundary.** `LeasingProcessAdapter` still implements `LeasingProcess`, but now stores every command
  in the transaction of the use case (`Outbox.schedule`). `LeasingProcessOutboxPublisher` sends the stored commands
  after the commit, from namastack's `@OutboxHandler`, through `StartProcessApi`, `CorrelationApi` and
  `UserTaskCompletionApi`.
- **Order.** The outbox key is the application id, so the commands of one application reach Zeebe in the order the
  use cases ran. A command that keeps failing holds back the later commands of its application.
- **Payload.** `LeasingProcessOutboxPublisher.EngineCommand` is a sealed type: start the process through its message
  start event, publish a message, complete a user task by its id. namastack stores the class name in `record_type`, so a
  rename or move strands the records still waiting: drain the outbox first.
- **User tasks are found in the request.** The task id comes from the `UserTaskSupport` pool, so the adapter looks
  it up before it stores the command. A missing task still answers the caller with 409; only "complete task `<id>`"
  waits in the outbox. A completion that fails while the task has left the pool counts as done.
- **Repeated sending.** namastack delivers at least once, and the process-engine-api carries no message id, so
  Zeebe cannot recognise a repeated message: a start or a message whose first attempt did reach the engine is
  published again on a retry. The catch events of this process wait for each message once, and a message start event
  starts no second instance while one is active for the application.
- **Configuration and schema** as in `zeebe-native`: polling every 200 ms, ten retries with an exponential back-off
  from 1 s to 1 min, then the fallback handler logs and leaves the record FAILED; metrics from
  `namastack-outbox-observability`. Flyway owns the tables (`V1__init.sql` holds namastack's script verbatim,
  `NamastackOutboxSchemaTest` guards it); the tests on H2 let namastack create them.
- **Later.** Once the adapter ships an outbox of its own (process-engine-adapters-camunda-8#152), this example
  switches to it and drops namastack.

## Consequences

- **Positive:** a use case and its engine command commit or roll back together. A worker never reads data the use
  case has not committed yet. A failed send is retried by the outbox, not by the client.
- **Negative / trade-offs:** the engine moves on a little later. A FAILED record stops its application until an
  operator repairs or deletes it; the read model shows nothing of it, the log and the metrics do. Without a message
  id, a retried start or message can reach Zeebe twice.
- **Neutral:** delivered records are deleted (`delete-completed-records: true`); FAILED records stay until someone
  removes them.
