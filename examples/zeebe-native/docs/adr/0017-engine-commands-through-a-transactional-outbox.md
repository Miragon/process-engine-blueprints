# 0017 — Engine commands go through a transactional outbox

- **Status:** Accepted
- **Date:** 2026-12-10

## Context

Zeebe runs outside the service's database, so a use case and the engine command it sends cannot share a
transaction. Before this decision `LeasingProcessAdapter` called Zeebe inside the transaction of the use case:

- A use case that rolled back after the call had still started the process, published the message or completed
  the user task.
- The engine moved on before the commit. Selecting an alternative bike saves the bike and completes the
  clarification in one transaction; the job worker the completion woke up could read the portfolio before the bike
  was committed.
- A call that failed after Zeebe had taken it failed the request, and the client's retry sent the command twice.

## Decision

The engine commands go through a transactional outbox, with
[namastack-outbox](https://github.com/namastack/namastack-outbox) (JDBC starter 2.0.0) rather than a relay of our own.

- **Transaction boundary.** `LeasingProcessAdapter` still implements `LeasingProcess`, but now stores every command
  in the transaction of the use case (`Outbox.schedule`) instead of calling Zeebe. A rollback leaves no command; a
  commit leaves exactly one. `LeasingProcessOutboxPublisher` sends the stored commands after the commit, from
  namastack's `@OutboxHandler`.
- **Order.** The outbox key is the application id, so the commands of one application reach Zeebe in the order the
  use cases ran. A command that keeps failing holds back the later commands of its application.
- **Payload.** `LeasingProcessOutboxPublisher.EngineCommand` is a sealed type: start the process through its message
  start event, publish a message, complete a user task by its key. namastack stores the class name in `record_type`,
  so a rename or move strands the records still waiting: drain the outbox first.
- **Repeated sending.** namastack delivers at least once. A message carries the id `<applicationId>-<messageName>`;
  Zeebe answers a second message with that id ALREADY_EXISTS while the first is buffered, which counts as delivered.
  A user task that is gone (NOT_FOUND) counts as completed.
- **User tasks are found in the request.** Only the engine knows the key of a user task, so the adapter looks it up
  before it stores the command. A missing task still answers the caller with 409; only "complete task `<key>`" waits
  in the outbox.
- **Message time to live stays 10 s.** It counts from the publication, so a command sent some 200 ms after the
  commit gives a subscription as long to open as before. It is also the window in which Zeebe recognises a
  repeated message id: the first retries (1 s, 2 s, 4 s) fall into it, a much later retry of a message whose
  first attempt did reach Zeebe can publish it a second time. The catch events of this process wait for each
  message once, and a message start event starts no second instance while one is active for the application.
- **Configuration** (`application.yaml`, `namastack.outbox`): polling every 200 ms; ten retries with an exponential
  back-off from 1 s to at most 1 min (about five minutes in all); then the fallback handler logs the command and
  leaves the record FAILED. namastack's metrics come from `namastack-outbox-observability` on `/actuator/prometheus`.
- **Schema.** Flyway owns the outbox tables: `V1__init.sql` holds namastack's `schema/postgres/outbox-tables.sql`
  verbatim, and namastack's own schema initialisation is off. `NamastackOutboxSchemaTest` fails when a new library
  version changes that script. The tests run on H2 without Flyway and let namastack create its tables.

## Consequences

- **Positive:** a use case and its engine command commit or roll back together. A job worker never reads data the
  use case has not committed yet. A failed send is retried by the outbox, not by the client.
- **Negative / trade-offs:** the engine moves on a little later, so the write endpoints are as asynchronous as before
  but no longer fail when Zeebe is down. A FAILED record stops its application until an operator repairs or deletes
  it; the read model shows nothing of it, the log and the metrics do. The mail of a notification may go out twice
  when a job worker runs twice; the notification port has no key to recognise it by.
- **Neutral:** delivered records are deleted (`delete-completed-records: true`). FAILED records stay until someone
  removes them, as do the rows of `processed_operations` ([ADR-0016](0016-job-workers-run-their-work-once-per-operation.md)).
