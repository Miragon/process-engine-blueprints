# Architecture decisions

**The question:** which separate decisions hide behind "which engine should we use"?

**In one sentence:** there are four questions, and they can be answered independently: where the engine runs,
who shares and operates it, how your business logic connects to it, and which API your code is written against.

Mixing them up leads to wrong shortcuts such as "embedded means monolith" or "workers mean a central platform".

Statements with a tag like `[S11]` are backed by a [source](../sources.md). Everything marked *Opinion* is our
assessment.

## 1. Where does the engine run?

```mermaid
flowchart LR
    subgraph embedded["Embedded"]
        direction TB
        s1["Your service<br/>business logic + engine"]
        d1[("One database")]
        s1 --> d1
    end
    subgraph remote["Remote"]
        direction TB
        s2["Your service<br/>business logic"]
        e2["Engine<br/>its own process or cluster"]
        d2[("Service data")]
        d3[("Engine data")]
        s2 -- "network" --> e2
        s2 --> d2
        e2 --> d3
    end
```

- **Embedded:** the engine is a library inside your service. It starts and stops with the service and can use
  the same database and the same transaction.
- **Remote:** the engine is its own process, or a cluster. Your service talks to it over the network.

Camunda 7 and its forks (CIB seven, Operaton, Fluxnova) support both. Camunda 8 is always remote: its engine
is a cluster your code connects to as a client `[S6]`. Temporal is always remote as well `[S8]`.

## 2. Who shares and operates it?

Independent of where it runs: is the engine **one team's component** or a **platform several teams use**?

- An embedded engine belongs to the service it lives in. The team that runs the service runs the engine.
- A remote engine can serve one service (as in the `-remote` examples here) or many. A shared engine needs an
  owner: someone upgrades it, monitors it and decides who may deploy what.

*Opinion:* a shared platform changes who is responsible and adds coordination. It is not automatically the
better or the cheaper choice.

## 3. How does business logic connect?

There are two basic styles.

```mermaid
sequenceDiagram
    participant E as Engine
    participant C as Your code
    Note over E,C: Push: the engine calls your code
    E->>C: execute (in the engine's transaction)
    C-->>E: return or throw
    Note over E,C: Pull: your code fetches work
    C->>E: fetch and lock jobs
    E-->>C: job
    C->>E: complete, or report a failure
```

- **Push (delegate):** the engine calls a class in the same JVM, in Camunda 7 terms a `JavaDelegate` `[S13]`.
  This only works with an embedded engine. The call runs inside the engine's transaction `[S11]`.
- **Pull (worker):** your code asks the engine for work, does it, and reports the result: an *external task*
  in Camunda 7 terms `[S12]`, a *job worker* in Camunda 8 `[S7]`. The step is a network round trip with its own
  transaction on each side.

A worker is **not** tied to one way of running the engine. A worker can live in the same service as an embedded
engine, and several teams' workers can share one remote engine. In this repository, the `-embedded` examples
use delegates and the `-remote` and Zeebe examples use workers; that is a choice of these examples, not a law.

What changes with the style:

| | Push (delegate) | Pull (worker) |
|---|---|---|
| Transaction | engine state and your data can commit together when both use the same transaction manager and data source `[S11]` | two transactions: your data commits, then the completion is sent |
| A step fails | the transaction rolls back to the last wait state `[S11]` | the worker reports the failure, or its lock runs out and the job is handed out again `[S7]` |
| What your code must handle | long calls hold the transaction open | the same job can arrive more than once, so the step must be idempotent `[S7]` |
| Deployment | engine and logic deploy together | engine and workers deploy and scale separately |

One limit applies to both: a shared transaction covers your database. It does **not** cover a call to another
system. If a delegate calls a REST API and the transaction rolls back afterwards, the call has still happened.

## 4. Which API is the code written against?

- **The engine's own API:** `RuntimeService` and `JavaDelegate` on Camunda 7 compatible engines, the Camunda
  client and job workers on Camunda 8. Everything the engine can do is available.
- **An abstraction:** the bpm-crafters *process-engine-api* `[S9]` or *VanillaBP* `[S10]`. Your code starts
  processes, correlates messages and handles tasks through engine-neutral interfaces; an adapter translates.

Each example also puts the engine behind its own ports (hexagonal architecture), so the domain and the use cases
never import an engine class. That is a third, lighter form of the same idea.

*Opinion:* an abstraction reduces how much code names the engine. It does not make a switch free. The model's
technical attributes, the transaction behaviour, operations and every feature the abstraction does not cover
stay engine-specific.

## How the examples combine the four

| Example family | 1. Runs | 2. Operated by | 3. Logic connects by | 4. API |
|---|---|---|---|---|
| `<engine>-embedded` | embedded | the service's team | delegates (push) | the engine's own |
| `<engine>-remote` | remote, one engine host per example | the same team, as a second deployable | external tasks (pull) | the engine's own |
| `<engine>-process-engine-api` | embedded (CIB seven, Operaton) or remote (Zeebe) | as above | workers of the process-engine-api | process-engine-api |
| `zeebe-native` | remote cluster | whoever runs the cluster | job workers (pull) | the engine's own |
| `zeebe-vanillabp` | remote cluster | whoever runs the cluster | VanillaBP task methods | VanillaBP |
| `temporal-native` | remote | whoever runs Temporal | activities, workflows written in code | Temporal's own |

The full list with languages and status is in [Which example do I need?](../choose.md#the-examples-side-by-side).

## Next steps

- [Which example do I need?](../choose.md): from these questions to one example
- [FAQ](../faq.md): "Does embedded mean monolith?" and other short answers
