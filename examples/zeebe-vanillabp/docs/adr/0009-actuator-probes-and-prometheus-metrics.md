# 0009 — Actuator probes and Prometheus metrics

- **Status:** Accepted
- **Date:** 2026-12-01

## Context

The backend shipped no operational endpoints: no health check for an orchestrator to probe, no
metrics for monitoring to scrape. A greenfield template that aims to be "production-shaped" should be
deploy- and ops-ready out of the box. Spring Boot makes this cheap — `spring-boot-starter-actuator`
plus a Micrometer registry — so the cost/benefit is clearly in favour. The open question was only
*how much* to expose, and whether the external Camunda 8 / Zeebe engine needs its own health
contributor.

## Decision

We add **`spring-boot-starter-actuator` + `micrometer-registry-prometheus`** (via the
`defaultService` bundle in `gradle/libs.versions.toml`) and expose a **minimal, documented set** in
`application.yaml`: `health`, `info`, `metrics`, `prometheus`. Health **liveness/readiness groups**
are enabled (`management.endpoint.health.probes.enabled=true`), giving `/actuator/health/liveness`
and `/actuator/health/readiness` for orchestration. `springBoot { buildInfo() }` populates
`/actuator/info`.

We **do not** add a custom Zeebe health contributor of our own: the broker is external infrastructure with its own
health surface, and actuator's built-in `db` indicator already covers the app's own Postgres
read-model. VanillaBP 2 contributes a `vanillabp` component to `/actuator/health` by itself, which reports DOWN
while the Camunda cluster does not answer; we keep it, because the application cannot do its work without the cluster,
and it stays out of the liveness and readiness groups, so an orchestrator does not restart or drain the service for an
outage of the cluster ([ADR-0015](0015-vanillabp-2-outbox-delivery-record-and-its-tables.md)). We set **`show-details: never`** because this blueprint ships no authentication and
`/actuator` is therefore publicly reachable — a one-line comment in `application.yaml` documents how to
flip it to `always`. **OpenTelemetry tracing is deferred** as a natural but non-required next step.

The actuator paths sit outside springdoc's `paths-to-match: /api/**`, so the checked-in
`openapi/openapi.json` contract (see [ADR-0003](0003-openapi-as-the-checked-in-contract.md)) is
unaffected.

## Consequences

- **Positive:** the app is orchestration- and observability-ready out of the box; probes and a
  Prometheus scrape endpoint exist with no bespoke code, the built-in `db` indicator reflects the
  Postgres read-model the app depends on, and VanillaBP's `vanillabp` component and its `vanillabp.outbox.*` metrics
  show what waits for the cluster.
- **Negative / trade-offs:** with no Spring Security in the repo, `/actuator` is open — acceptable
  for a local/blueprint stack but a follow-up (auth, or binding management to a separate port) before
  real production exposure; component-level health detail is hidden by default as a result.
- **Neutral:** the overall `/actuator/health` is DOWN while the cluster is unreachable, whereas liveness and readiness
  stay UP. OpenTelemetry tracing remains available as a later addition, tracked separately.
