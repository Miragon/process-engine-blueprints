# REST scenarios

A [Bruno](https://www.usebruno.com) collection that drives the bike-leasing process end to end against
a **running** engine host and worker — either variant, they expose the same API. The worker's domain
endpoints (`:8107`) trigger the business actions and complete the user tasks; the Operaton
`/engine-rest` API (`:8207`) fires timer jobs, so the whole flow runs without real 14-day waits. CI
runs the collection against both variants on every pull request.

```bash
npx --yes @usebruno/cli@4.0.0 run . --env local -r --exclude-tags=demo-data
```

| Folder | Scenario |
|---|---|
| `00-demo-data` | seven cases left open for a demo, one per state: waiting for the signature, waiting for the handover, in the withdrawal period, active, rejected, an alternative waiting in the inbox, withdrawn with the return clarification open. CI skips it (tag `demo-data`) |
| `01-happy-path` | submit → sign the contract → report the handover → active lease |
| `02-escalation` | the signature deadline passes and the application is rejected |
| `03-abort` | the customer withdraws after signing for a custom build the dealer cannot cancel; the return is clarified, the costs booked and the contract compensated |
| `04-not-solvent` | the DMN rejects the applicant |
| `05-bike-unavailable` | the bike is out of stock and the customer picks an alternative |
| `06-incident-demo` | a failing external task runs out of retries and raises an incident |
| `07-list-and-inbox` | the list and task-inbox endpoints |
| `08-alternative-declined` | the bike is out of stock and no alternative is found; contract and policy are compensated, no order is cancelled |
| `09-invalid-request` | invalid input is refused with a 400: a request without income, an accepted alternative without a bike, a bike the catalogue does not know |
| `11-abort-order-cancelled` | the customer withdraws after signing; the dealer cancels the order, so no return has to be clarified |

Fill an empty stack with demo cases:

```bash
npx --yes @usebruno/cli@4.0.0 run 00-demo-data --env local -r
```

The suite polls for eventual consistency instead of sleeping (see
[ADR-0012](../docs/adr/0012-polling-for-eventual-consistency-in-e2e-tests.md)): the worker and the
engine commit independently, so a status in the worker's read model can be visible before the engine
has reached the matching wait state. The shared `pollApp` / `pollEngine` / `pollMessageSubscription`
helpers live in
`collection.bru`; budgets are env-driven (`pollTimeoutMs` / `pollIntervalMs`). **Pin the CLI to
`@usebruno/cli@4.0.0`** — the script sandbox's capabilities can shift between majors.

## 📮 Start a case by hand

`POST http://localhost:8107/api/bike-leasing`

```json
{ "customerName": "…", "email": "…", "age": 35, "monthlyNetIncome": 3500, "bikeId": "BIKE-900" }
```

`age` and `monthlyNetIncome` feed the `checkCreditRating` DMN, which the engine evaluates. `bikeId` must
name a bike of the catalogue (`GET /api/bikes`); an unknown id is refused with 400. It is the *only* bike
attribute the engine ever carries: the descriptive `bikeModel` lives in a separate **bike portfolio**
aggregate in the worker's own database, seeded on start-up — never as a process variable — and
`GET /api/bike-leasing/{id}` resolves it back from there. Availability is decided by the
`BikeDealerPort` outbound adapter, whose small out-of-stock deny-list drives the branch.

Beyond starting and advancing a case, the worker exposes a small read surface: `GET /api/bikes` (the
seeded catalogue), `GET /api/bike-leasing` (a paged, status-filterable list) and
`GET /api/tasks/clarify-alternative` (the inbox of applications parked on the alternative-clarification
task, correlated by business key and never by a raw engine task id). An application moves through
`RECEIVED → ORDERED → HANDED_OVER → ACTIVE`, or ends as `WITHDRAWN → CANCELLED` or `REJECTED`.

## 🔁 User tasks

Neither user task has a form; both are completed through the worker's domain endpoints
([ADR-0015](../docs/adr/0015-user-tasks-without-forms.md)):

- **Clarify alternative with customer:** `POST /api/bike-leasing/{id}/clarify-alternative` hands the
  chosen `bikeId`, a bike of the catalogue, to the process, and the re-order reads it and persists it on
  the application.
- **Clarify return with supplier:** `POST /api/bike-leasing/{id}/clarify-return` confirms that the return
  is arranged with the supplier; the process then books the costs.
- **Which withdrawal clarifies a return:** the simulated dealer refuses to cancel the order of the custom
  build `BIKE-CUSTOM` (`03-abort`), so the return is clarified and the costs booked; it cancels every other
  order right away (`11-abort-order-cancelled`).

## 🚨 Incident demo

To teach **transaction boundaries, retries and incidents**, submit a request for the poison bike
`BIKE-FAIL`: the simulated dealer outage fails the *Order bike from dealer* external task, its retries
count down (3 attempts, 10 s apart), and an **incident** appears in the Cockpit to analyze and retry.
`06-incident-demo/` has the requests ready to run.
