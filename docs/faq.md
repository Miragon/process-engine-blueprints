# FAQ

## In two minutes

A process engine keeps track of long-running cases and continues them when something happens. It does not
contain your business logic. Before you pick a product, answer four separate questions: where the engine runs,
who operates it, how your code connects to it, and which API your code is written against
([Architecture decisions](foundations/architecture-decisions.md)). Every answer buys something and costs
something:

| Choice | You gain | You pay with |
|---|---|---|
| An engine at all | visible state, timers, retries, history, one diagram for business and IT | a component to learn, run and upgrade |
| Embedded | one deployable, one transaction with your data | engine and service share a lifecycle |
| Remote | independent deployment and scaling | a network: retries, idempotent steps, more to operate |
| An abstraction | less code that names the engine | another layer, and only the features it covers |

The answers below are short. *Opinion* marks our assessment; tags like `[S7]` point to the
[sources](sources.md).

## Do I need a process engine?

Not always. *Opinion:* an engine pays off when a process waits for people, other systems or deadlines, when
steps must be undone after later failures, or when others need to see where a case stands. A flow that finishes
in one request does not need one. See
[When an engine pays off](foundations/process-engine.md#when-an-engine-pays-off-and-when-it-does-not).

## Does the engine contain my business logic?

No. The engine decides *when* the next step runs and remembers the state. *What* a step does is your code, a
person or another system. In the examples, each delegate or worker calls exactly one use case and nothing else;
see the [walkthrough](walkthrough.md#2-the-glue-a-delegate).

## Does embedded mean monolith?

No. Embedded says the engine runs inside one service. That service can be one of many, each with its own
embedded engine. What embedded does couple is the engine and *that* service: they deploy, scale and upgrade
together.

## Does a worker mean a central engine platform?

No. A worker is a way to connect logic: your code pulls work instead of being called. Workers can serve an
engine that belongs to one team, and the process-engine-api examples run workers against an embedded engine.
See [Architecture decisions](foundations/architecture-decisions.md#3-how-does-business-logic-connect).

## Is BPMN portable between engines?

The notation is a standard; an executable model is only partly portable. The diagram and the flow carry over.
The technical attributes (which code runs, expressions, retries) are engine-specific, and Camunda 7 compatible
engines and Camunda 8 use different ones. See
[A model is not the whole application](foundations/reading-bpmn.md#a-model-is-not-the-whole-application).

## Does an abstraction make switching engines free?

No. *Opinion:* an abstraction such as the process-engine-api `[S9]` or VanillaBP `[S10]` reduces the code that
has to change. The model, the transaction behaviour, operations and every feature outside the abstraction still
change with the engine. Plan a switch as a migration, with or without one.

## What happens when a step fails?

It depends on the kind of failure:

- **An expected business outcome** ("bike unavailable") is reported as a BPMN error and continues on a path the
  model defines.
- **A technical failure** (a system is down) is retried by the engine. When the retries are used up, the
  instance stops with an incident. After the cause is fixed, operations retries the step and the instance
  continues from there.

With a remote engine there is one more case: the network or the worker fails after the work is done but before
the engine hears about it. The engine then hands out the job again `[S7]`, so the step must be safe to run
twice. Try the first two in the [walkthrough](walkthrough.md#5-watch-a-step-fail).

## Is everything in one transaction with an embedded engine?

Only what uses the same database transaction: engine state and your own data, if both are configured on the
same data source and transaction manager `[S11]`. A call to another system, an e-mail or a message on a broker
is not part of it and is not rolled back.

## Camunda 7 is end of life. What now?

The Community Edition reached its end of life in October 2025; the Enterprise Edition has long-term support
until April 2030 `[S1]`. The forks CIB seven `[S2]`, Operaton `[S3]` and Fluxnova `[S4]` continue the code
base, and Camunda 8 is a different engine with a different architecture `[S6]`. *Opinion:* a fork keeps your
code and models close to what they are; it does not remove the coupling your application has to the engine.
[Which example do I need?](choose.md) compares the options on one process.

## Which example should I start with?

If you only want to see one: [`cibseven-embedded`](../examples/cibseven-embedded/README.md), which the
[walkthrough](walkthrough.md) follows. For your own project, answer the four questions in
[Which example do I need?](choose.md).

## Where are timers, migration, operations and testing explained in depth?

Not here yet. Pages on testing, transactions and idempotency, versioning and migration, and operations are
planned. For one concrete problem, look at the
[process-engine-recipes](https://github.com/Miragon/process-engine-recipes): each recipe solves one, for example
process tests with real delegates or streaming process events to an event bus.
