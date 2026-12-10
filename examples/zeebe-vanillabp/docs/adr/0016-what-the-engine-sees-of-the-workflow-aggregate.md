# 0016 — What the engine sees of the workflow aggregate

- **Status:** Accepted
- **Date:** 2026-12-01

## Context

`LeasingApplicationAggregate` is the row the workflow tasks and the persistence share, and VanillaBP hands the BPMS the readable
properties of it at every sync point: the start, the end of each task, a message, a user task completion. Customer name, e-mail,
bike, order, contract and status must not end up in the engine, where Operate shows every variable. VanillaBP 1 serialised the
aggregate with Jackson, so a whitelist (`@JsonAutoDetect(NONE)` plus `@JsonProperty`) decided. VanillaBP 2 never runs Jackson:
it reads what the SPI annotations name, only booleans and text travel unasked, and every other type has to be declared.

The model also runs tasks next to each other on this row: the fork after the signature (insurance and bike order), the reminder
timer, and the compensation. VanillaBP 2 warns at the start about a process with parallel branches whose aggregate has no
version attribute.

## Decision

The aggregate is `@NoSyncWithBPMS`, and `@SyncWithBPMS` names exactly four getters: `age` and `monthlyNetIncome`, the inputs of
the credit-rating decision, and `alternativeFound` and `cancellationPossible`, the two gateway decisions. The id travels as the
technical key and is never named. The four are declared in `application.yaml` (`declared-aggregate-values`, for both processes,
because the called process shares the aggregate), since `int`, `double` and `Boolean` are not booleans or text. A decision which
is not taken yet travels as a variable with the value `null`. `LeasingApplicationAggregateTest` pins the annotations and
`BikeLeasingProcessTest` pins what the engine holds: `applicationId`, those four, and `solvent`, which the decision adds.

**Concurrency is reviewed, not versioned.** The aggregate carries Hibernate's `@DynamicUpdate`, so a transaction writes only
the columns it changed, and `concurrent-branches-reviewed: true` answers the warning for `bikeLeasingProcess`. The review: no two
branches write the same attribute. `OrderBike` writes `orderId` and `status`; `SendContract` `contractId`; `ActivateLeasing`,
`SendRejection` and `SendCancellationConfirmation` `status`, on paths which exclude each other; `RequestCancellation`
`cancellationPossible`; the two clarify tasks their task-id columns; the insurance, the reminder, the contract and policy
cancellation and the cost booking write nothing. A `@Version` attribute is the way out if a branch ever writes what another
writes; it would break the start, which saves the same row twice (the repository, then VanillaBP with a fresh instance).

## Consequences

- **Positive:** the set of values the engine sees is two lines of annotations and four lines of configuration, checked by two
  tests; no personal data reaches Operate; the two branches of the fork do not overwrite each other.
- **Negative / trade-offs:** a new value for a gateway or a decision is three edits (the annotation, the declaration for each
  process that shares it, the pinned list in the tests), and a forgotten declaration of a non-text type is only noticed at the
  start; the concurrency review is a statement about the current model, and a model change which lets two branches write the
  same attribute silently breaks it, so [`review-process`](../../.claude/skills/review-process/SKILL.md) checks it.
- **Neutral:** the id is always shared, so the engine can correlate without an annotation.
