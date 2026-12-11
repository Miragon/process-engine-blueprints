# 0017 — Engine commands go through a transactional outbox

- **Status:** Accepted
- **Date:** 2026-12-10

## Context

The CIB seven engine runs in its own application with its own database, so a use case of the worker and the engine
command it sends cannot share a transaction. Before this decision `RemoteLeasingProcessAdapter` called the engine
REST API inside the transaction of the use case:

- A use case that rolled back after the call had still started the process, correlated the message or completed
  the user task.
- The engine moved on before the commit. Selecting an alternative bike saves the bike and completes the
  clarification in one transaction; the external-task worker the completion woke up could read the portfolio before
  the bike was committed.
- A call that failed after the engine had taken it failed the request, and the client's retry sent the command twice.

## Decision

The engine commands go through a transactional outbox, with
[namastack-outbox](https://github.com/namastack/namastack-outbox) (JDBC starter 2.0.0) rather than a relay of our own.

- **Transaction boundary.** `RemoteLeasingProcessAdapter` still implements `LeasingProcess`, but now stores every
  command in the transaction of the use case (`Outbox.schedule`). A rollback leaves no command; a commit leaves exactly one.
  `LeasingProcessOutboxPublisher` sends the stored commands after the commit, from namastack's `@OutboxHandler`,
  through the generated REST client.
- **Order.** The outbox key is the application id, so the commands of one application reach the engine in the order
  the use cases ran. A command that keeps failing holds back the later commands of its application.
- **Payload.** `LeasingProcessOutboxPublisher.EngineCommand` is a sealed type: start the process through its message
  start event, correlate a message by business key, complete a user task by its id. namastack stores the class name
  in `record_type`, so a rename or move strands the records still waiting: drain the outbox first.
- **Repeated sending.** namastack delivers at least once, and the engine keeps no message ids. So a command that is
  sent again (`failureCount > 0`) checks what the earlier attempt left behind:
  - a start finds a process instance with the application id as business key and sends nothing;
  - a message that no longer correlates (400) was taken by the earlier attempt and counts as delivered;
    on the first attempt the same answer is an error, and the outbox tries again;
  - a user task whose completion fails and that no longer exists (`GET /task/{id}` answers 404) was completed
    before. The engine answers the completion of a missing task with 500, not 404, hence the second call.
- **User tasks are found in the request.** Only the engine knows the id of a user task, so the adapter looks it up
  before it stores the command. A missing task still answers the caller with 409; only "complete task `<id>`" waits
  in the outbox.
- **Configuration** (`application.yaml`, `namastack.outbox`): polling every 200 ms; ten retries with an exponential
  back-off from 1 s to at most 1 min (about five minutes in all); then the fallback handler logs the command and
  leaves the record FAILED. namastack's metrics come from `namastack-outbox-observability` on `/actuator/prometheus`.
- **Schema.** Flyway owns the outbox tables: `V1__init.sql` holds namastack's `schema/postgres/outbox-tables.sql`
  verbatim, and namastack's own schema initialisation is off. `NamastackOutboxSchemaTest` fails when a new library
  version changes that script. The tests run on H2 without Flyway and let namastack create its tables.

## Consequences

- **Positive:** a use case and its engine command commit or roll back together. An external-task worker never reads
  data the use case has not committed yet. A failed send is retried by the outbox, not by the client.
- **Negative / trade-offs:** the engine moves on a little later, so the write endpoints are as asynchronous as before
  but no longer fail when the engine is down. A FAILED record stops its application until an operator repairs or
  deletes it; the read model shows nothing of it, the log and the metrics do. A message that a retry finds
  uncorrelated is taken as delivered even when the token had moved on for another reason. The mail of a
  notification may go out twice when a worker runs twice; the notification port has no key to recognise it by.
- **Neutral:** delivered records are deleted (`delete-completed-records: true`). FAILED records stay until someone
  removes them, as do the rows of `processed_operations` ([ADR-0016](0016-external-task-workers-run-their-work-once-per-operation.md)).
