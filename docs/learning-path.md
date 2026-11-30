# Learning path

Read a concept first, then look at the example that shows it. Each step names what you can do afterwards, so
you can check yourself.

Times are estimates and have not been measured with readers yet.

![The learning path in six steps: process engine, reading BPMN, architecture, choose, read the code, run a case](images/learning-path.svg)

## The steps

| # | Step | Afterwards you can … | Time |
|---|---|---|---|
| 1 | [A process engine in 10 minutes](foundations/process-engine.md) | say what the engine stores and coordinates and what a person, your code or another system does | 10 min |
| 2 | [Reading BPMN](foundations/reading-bpmn.md) | follow the MiraVelo diagram from the start event to each end event and name what the diagram leaves out | 5 min |
| 3 | [Architecture decisions](foundations/architecture-decisions.md) | keep four questions apart: where the engine runs, who operates it, how logic is connected, which API the code uses | 10 min |
| 4 | [Which example do I need?](choose.md) | name the benefit and the cost of a choice for two different situations | 10 min |
| 5 | [Walkthrough](walkthrough.md), reading | point to the model, the glue code, the business logic and the process test of one example | 15 min |
| 6 | [Walkthrough](walkthrough.md), running | start a case over REST, watch it wait, and see a failed step become an incident | 20 min |
| 7 | A second example of your choice from [the matrix](choose.md#the-examples-side-by-side) | show where two examples differ in code, and where they do not | open |

## Three routes

- **10 minutes, overview:** step 1.
- **25 minutes, foundations and decision:** steps 1, 3 and 4. Skim step 2 if BPMN is new to you.
- **60 minutes, with hands on the keyboard:** steps 1 to 6. You need JDK 21 and Docker or Podman for step 6.

## For trainers

Each step pairs a concept with something to observe:

| Concept | Where to observe it |
|---|---|
| Wait state | After submitting a case in the [walkthrough](walkthrough.md#4-run-a-case), the instance waits for the signed contract |
| Timer | The 7-day reminder and the 14-day deadline; the REST scenarios fire them by hand, see `bruno/02-escalation` in an example |
| BPMN error | `OrderBikeDelegate` turns "bike unavailable" into the boundary event of the model, see [walkthrough, step 2](walkthrough.md#2-the-glue-a-delegate) |
| Incident | `bruno/06-incident-demo` in an example: a job runs out of retries |
| Process test | `BikeLeasingProcessTest` in an example, see [walkthrough, step 3](walkthrough.md#3-the-proof-a-process-test) |

## What is still missing

This path covers the foundations and one example. Pages on each engine, on each integration style, and on
testing, transactions and idempotency, versioning and migration, and operations are planned
(issue #117).
