# 0016 — No outbox: starts are idempotent, signals are not solved here

- **Status:** Accepted
- **Date:** 2026-12-10

## Context

The engine examples keep the engine and the service's database consistent in two directions: a worker
delivered again does not repeat its work, and an engine command is sent exactly when the business data is
committed. The BPMN examples against a remote engine send their commands through a transactional outbox and record
the operations their workers ran; the embedded ones let the engine join the use case's transaction.

This example shares its domain, its application services and their guards with `zeebe-native`, so it has the same
shape: a `@Transactional` use case saves its data and tells Temporal inside the transaction (`LeasingProcessAdapter`
starts the workflow, sends a signal or an update). Temporal is a server of its own, so the two cannot commit
together:

- A use case that rolls back after the call has still started the workflow or delivered the signal.
- The workflow can run its next activity before the commit. Selecting an alternative bike saves the bike and sends
  the `clarifyAlternative` update in one transaction, so `orderBike` can read the portfolio before the bike is in it.
- Activities are retried at least once. An activity whose result is lost after its use case committed runs again.

## Decision

This example gets **no outbox and no operation log**. It relies on what Temporal and the shared domain already give:

- **Starts are idempotent.** The workflow id is the application id. While a workflow with that id runs, Temporal
  refuses a second start, so the same application never runs twice.
- **Signals are idempotent in the workflow.** `contractSigned`, `handoverReported` and `applicationWithdrawn` only set
  a flag, so a repeated signal changes nothing. A signal to a workflow that has ended is dropped (the adapter catches
  `WorkflowNotFoundException`); the domain's status guards answer a withdraw or handover the state does not allow
  with 409 before the signal is sent.
- **Updates answer the caller.** `clarifyAlternative` is a Temporal update: the call waits for the workflow, so a
  missing clarification still answers 409.
- **Activities lean on the guards of the domain**: `OrderBikeService` returns the stored order, and the dealer
  gets the application id as an idempotency key; `SendContractService` issues no second contract.

The ordering of a signal or an update against the commit of its use case is **not solved here**: no outbox and no
send after the commit.

## Consequences

- **Positive:** no table and no relay of its own; the example stays the plain Temporal counterpart of
  `zeebe-native`.
- **Negative / trade-offs:** a rollback after a signal or an update does not take it back, and an activity can read
  data from before the commit of the use case that woke it (a premature read). A retried activity whose use
  case has no guard repeats its side effect, such as a mail. A project that needs this solved writes the data from an
  activity of the workflow, or sends the command after the commit through an outbox as `zeebe-native` does.
- **Neutral:** this example is a beta ([ADR-0014](0014-temporal-as-a-beta-next-to-the-bpmn-engines.md)); the decision
  is revisited if it leaves the beta.
