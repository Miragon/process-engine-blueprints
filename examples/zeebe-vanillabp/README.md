# MiraVelo bike leasing (Camunda 8 + VanillaBP)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

A solution template to fork for automating a business process on [Camunda 8](https://camunda.com)
(Zeebe, self-managed): one complete, production-shaped BPMN service with Spring Boot that targets an
external Zeebe broker and binds each BPMN task to a use case through [VanillaBP](https://www.vanillabp.io)
2.0 (adapter `2.0.0-8.10`, Camunda 8.10). The first rebuild on VanillaBP 1 is written up in
[docs/vanillabp-spike.md](docs/vanillabp-spike.md), together with what 2.0 changed.

> [!WARNING]
> **Experimental.** This example is only a test for now: it is not listed in the overview of this
> repository yet, and it may change or go away without notice.

<!-- variant:blueprint -->
## Pick your stack

| | [`kotlin-gradle/`](kotlin-gradle/README.md) | [`java-maven/`](java-maven/README.md) |
|---|---|---|
| **Stack** | Kotlin 2.4 · Gradle | Java 21 · Maven |
| **Choose it when** | you are free to choose — **our recommendation** | Java + Maven is your standard, or you are in a training |

Both run the same process behind the same REST contract; CI keeps their models and configuration
identical. Building on one? [Turn the repo into a single-stack starter](docs/starter.md).
<!-- /variant:blueprint -->

## The process

![The bike-leasing process](docs/assets/bike-leasing.png)

**MiraVelo** is a fictional bike brand that sells on a leasing model. The service takes a leasing
application from the first request to an active lease and deliberately covers the BPMN elements you
meet in real processes: message start, VanillaBP workflow tasks and a DMN rule, an embedded
sub-process with an event-based gateway and reminder timer, a parallel fork/join, user tasks
completed through REST endpoints, compensation guarded by error and escalation events, a call
activity, a withdrawal event sub-process and a terminate end event.

## Quick start

Requires JDK 21 and Docker or Podman.

```bash
docker compose -f stack/docker-compose.yml up -d --wait   # Zeebe, Operate, Tasklist, Elasticsearch, Postgres
# variant:kotlin-gradle
cd kotlin-gradle && ./gradlew :service:app:bootRun   # service on :8111
# /variant:kotlin-gradle
# variant:java-maven
cd java-maven && ./mvnw -DskipTests install && ./mvnw -pl service/app spring-boot:run   # service on :8111
# /variant:java-maven
```

The service does not start without the cluster: VanillaBP waits up to ten minutes for it (`startup-wait`), which is why the stack
is started with `--wait`.

| What | URL | Login |
|---|---|---|
| Operate / Tasklist | <http://localhost:8211> | demo / demo |
| Swagger UI | <http://localhost:8111/swagger-ui.html> | |

Drive the whole process over REST: `cd bruno && npx --yes @usebruno/cli@4.0.0 run . --env local -r --exclude-tags=demo-data`.
Tests, ports and containers are in [CONTRIBUTING.md](CONTRIBUTING.md).

## Calls to Camunda survive an outage

VanillaBP 2 writes every call to the cluster as an entry of its **outbox**, in the transaction of the request, and sends it after
the commit: at least once, in order per aggregate, retried with backoff. It also records every task it hands to a handler, and
answers a task which the cluster delivers twice without running the handler again
([ADR-0015](docs/adr/0015-vanillabp-2-outbox-delivery-record-and-its-tables.md)). To see the outbox work, with the stack and the
service running:

```bash
docker compose -f stack/docker-compose.yml pause orchestration      # the cluster stops answering
curl -s localhost:8111/api/bike-leasing -H 'Content-Type: application/json' -d '{"customerName":"Alice Rider","email":"alice@example.com","age":35,"monthlyNetIncome":3500.0,"bikeId":"BIKE-900","bikeModel":"Gravel Explorer 900"}'
                                        # 200 and an applicationId: the application is stored
docker compose -f stack/docker-compose.yml exec postgres psql -U admin bikeleasing -c "select status, attempts from vanillabp_phase_two_outbox where status <> 'DONE'"
                                        # the start of its process waits in the outbox
docker compose -f stack/docker-compose.yml unpause orchestration    # the cluster is back: the process starts, the entry is DONE
```

Only the start survives an outage. Signing, the handover report and the withdrawal first ask the cluster whether the process
exists and fail at once while it does not answer. Keep the pause short (seconds): a broker which was frozen for more than
ten seconds reports itself unhealthy for up to a minute after it runs again. Reset the cluster **and** the database together (`docker compose -f stack/docker-compose.yml down -v`):
a new cluster next to the delivery log of the old one ends the start of the service on purpose.

## What's inside

| Path | Content |
|---|---|
| [`openapi/`](openapi/openapi.json) | the checked-in, drift-gated REST contract |
| [`bruno/`](bruno/README.md) | REST scenarios, how the user tasks are completed, the incident demo |
| [`stack/`](stack/docker-compose.yml) | the Camunda 8 self-managed dev stack |
| [`docs/`](docs/README.md) | the Architecture Decision Records and the VanillaBP spike write-up |

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) and [AGENTS.md](AGENTS.md).

## License

[MIT](LICENSE) © Miragon GmbH.
