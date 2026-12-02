# 0017 — Process tests start their own Camunda cluster

- **Status:** Accepted
- **Date:** 2026-12-02

## Context

VanillaBP's Camunda 8 adapter builds its own client while the Spring context starts. It deploys the models, waits for a cluster
which answers searches, and checks the version. Camunda Process Test (CPT) starts its container only after the context is loaded,
so a context which VanillaBP 2 starts has no cluster to find. CPT's other defaults fit an application that never keeps state
between tests, which this one does:

- it purges the cluster after each test, which removes the deployment the adapter made at the start and starts the keys of jobs
  and instances over, so VanillaBP's delivery log would take new jobs for repeated deliveries;
- it resets the cluster's clock after a test which moved it. The broker's timers, set while the clock was days ahead, are then
  due only when the clock gets there again: its health check and the end of every long poll of a job worker. The partition
  stays "unhealthy" and the workers get no answer until the cluster is restarted (the purge, which starts the partition afresh,
  is what makes the reset safe in CPT's own setup).

## Decision

The tests run on **one Camunda cluster per JVM, started before the first Spring context**: `CamundaCluster` in
`common-zeebe-test` starts a Testcontainers `camunda/camunda:8.10.13` with the settings CPT gives its own container (REST without
authentication, an in-memory secondary storage the adapter can search, a controllable clock). `CamundaClusterTest` is the base
class of every test which starts the application on that cluster:

- CPT runs in the **remote runtime** against that cluster, with **no purge** (`data-deletion-mode=none`) and **no clock reset**
  (`clock-reset-enabled=false`): the clock only moves forward.
- **`@DirtiesContext`** drops the context after the class, because a kept context keeps its job workers polling the shared
  cluster, where they take the jobs of the class which runs now. Every context gets a **database of its own**, so a delivery log
  never meets job keys of another context.
- **After each test** the instances which still run are cancelled (they would fire their timers when a later test moves the
  clock), and the partition is made healthy again. A jump of days leaves the broker's stream processor flagged "blocked", which
  CPT's readiness check before the next test does not tolerate, and the broker clears the flag only at its next evaluation, a
  minute later. The flag is set when the evaluation and the processor's tick, which fall due together, run in the wrong order,
  and one big step of the clock is a coin toss each time. The test moves the clock on in steps of six seconds, which the tick
  can follow, past that minute; this takes about two seconds.
- A test finds its process instance by the **application id** it submitted (the variable `applicationId`), never as "the" instance
  of the process: the cluster keeps the instances of earlier tests.

`ActuatorEndpointsTest` and `OpenApiSpecExportTest` run on the same cluster, since the application does not start without one.
The contract gate therefore needs Docker, as the process tests already do. PIT does not run them (it runs the domain's tests).
`TaskDeliveryTest` plays the BPMS with VanillaBP's **BPMS double** instead, because no cluster can be asked to hand a task out
twice. `OutboxResilienceTest` freezes the cluster with `docker pause`.

## Consequences

- **Positive:** the tests exercise the real engine, the real adapter, the outbox and the delivery record together; two tests show
  what VanillaBP 2 adds ([ADR-0015](0015-vanillabp-2-outbox-delivery-record-and-its-tables.md)); the whole class of process
  tests takes well under a minute on a started cluster.
- **Negative / trade-offs:** the build needs Docker (Testcontainers pulls the image once, about 1.2 GB); each test class pays about
  ten seconds when its context closes, because the REST long poll of the workers ends only then; a second cluster in one JVM next
  to a kept delivery log would make the application refuse to start, so there is one; the image tag is written in
  `CamundaCluster` and in `stack/docker-compose.yml`, and only the second is bumped by Dependabot.
- **Negative, from the build's fork setting:** the build runs every test class in its own JVM (Maven `reuseForks=false`, Gradle
  `forkEvery = 1`, set for the static repository cache of VanillaBP 1, which VanillaBP 2 no longer has). Every class which starts
  the application therefore starts a cluster of its own, about half a minute each, and the cluster is shared only by the tests of
  one class. A build which let several classes share a JVM would start one cluster for all of them.
- **Neutral:** the engine's clock runs ahead of the wall clock after the first test which moves it, and the broker logs a
  negative-latency warning once.

## Implementation notes

- A test which freezes the cluster keeps the freeze short: a broker which was frozen for more than ten seconds sees the same gap
  between two ticks as after a clock jump and flags its stream processor. `CamundaCluster.resume()` is safe to call from an
  `@AfterEach`, which runs before the cleanup of the base class.
- The BPMS double needs a few things the application's own configuration does not give it: a `resources-location` for the
  adapter id `test`, a `DummyTaskWiringSource` which names the processes and tasks (it parses no BPMN), the Camunda 8 adapter
  ranked below it with a dead address (so a developer's stack on `localhost:8211` is never touched), and a database of its own.
