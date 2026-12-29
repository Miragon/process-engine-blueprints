# Contributing

Thanks for your interest in the Operaton bike-leasing blueprint! Bug reports and feature ideas
are welcome as issues; we do not accept external pull requests.

## Getting started

```bash
git clone <this repository> process-engine-blueprints
cd process-engine-blueprints/examples/operaton-process-engine-api
npm ci && npm run hooks:install   # bpmnlint, bpmn-cli, pulse-cli + git hooks
```

You need **JDK 21**, **Node 26** (version in `.nvmrc`) (for the BPMN lint tooling), and **Docker (or Podman)** for
Postgres.

Run the app locally:

```bash
docker compose -f stack/docker-compose.yml up -d   # Postgres
./mvnw -DskipTests install                         # once on a fresh clone — installs the arch-tests jar into the local repo
./mvnw -pl service/app spring-boot:run             # backend + embedded engine on :8106
```

### Ports

| What | Port |
|---|---|
| Postgres | 5446 |
| Backend (REST + `/engine-rest`) | 8106 |
| Operaton Cockpit / webapps | 8106/operaton (admin/admin) |
| OpenAPI spec · Swagger UI | 8106/v3/api-docs · 8106/swagger-ui.html |
| Actuator (health · liveness/readiness · prometheus) | 8106/actuator |

The ports are fixed (see
[ADR-0006](docs/adr/0006-fixed-ports-for-v1-portless-as-the-upgrade.md)).

### Smoke test

Drive the running app with the Bruno API scenarios:

```bash
cd bruno && npx --yes @usebruno/cli@4.0.0 run . --env local -r --exclude-tags=demo-data
```

They start a case over the domain REST endpoints, complete user tasks and fire timer jobs via the
Operaton `/engine-rest` API, and assert the whole flow — happy path, escalation, abort (for the custom
build `BIKE-CUSTOM`, whose order the simulated dealer cannot cancel, so the return is clarified and the
costs booked), an abort whose order the dealer cancels right away (`11-abort-order-cancelled`), DMN
rejection, the bike-unavailable → alternative-selection loop, the incident demo, a declined
alternative (contract and policy are compensated, no order is cancelled), and a request without income
that is refused with a 400 before any process starts.

Fill an empty stack with demo cases: `00-demo-data` leaves seven cases open, one per state (waiting for
the signature, waiting for the handover, in the withdrawal period, active, rejected, an alternative
waiting in the inbox, withdrawn with the return clarification open). The run above skips it (tag
`demo-data`).

```bash
cd bruno && npx --yes @usebruno/cli@4.0.0 run 00-demo-data --env local -r
```

Confirm <http://localhost:8106/operaton> (admin/admin), <http://localhost:8106/swagger-ui.html> and
<http://localhost:8106/actuator/health> (status `UP`) all load.

## Run it in containers

The dev loop above runs the backend from source. To run it as an OCI image — **app + Postgres** —
build the image with Spring's buildpacks (no Dockerfile), then run it against Postgres. The rationale
is in [ADR-0011](docs/adr/0011-build-and-deployment-approach.md).

```bash
# 1. build the OCI image (Spring buildpacks — no Dockerfile). Produces operaton-process-engine-api-example/app:1.0-SNAPSHOT
./mvnw -DskipTests install && ./mvnw -pl service/app spring-boot:build-image -DskipTests

# 2. bring up Postgres
docker compose -f stack/docker-compose.yml up -d
```

**Podman:** `spring-boot:build-image` needs a Docker-API socket. Expose podman's and point the build at it:

```bash
podman system service --time=0 unix:///tmp/podman.sock &
export DOCKER_HOST=unix:///tmp/podman.sock
./mvnw -DskipTests install && ./mvnw -pl service/app spring-boot:build-image -DskipTests
```

**Configuration.** `application.yaml` ships dev defaults; the deploy-relevant values are read from the
environment (they win over the baked defaults):

| Env var | Purpose | Default |
|---|---|---|
| `SPRING_DATASOURCE_URL` | JDBC URL | `jdbc:postgresql://localhost:5446/bikeleasing` |
| `SPRING_DATASOURCE_USERNAME` / `_PASSWORD` | DB credentials | `admin` / `admin` |

> **Not production-hardened.** The image carries the example admin/admin credentials
> from `application.yaml`. Override them (and the DB credentials) before running anywhere real. Schema
> is owned by Flyway and Hibernate only validates ([ADR-0010](docs/adr/0010-flyway-for-database-migrations.md)),
> so the Postgres volume persists across `down`/`up` — reset it with `docker compose -f
> stack/docker-compose.yml down -v`.

## Scripts

```bash
# backend
./mvnw verify                           # arch + unit + process + model validation + spec export
./mvnw -DskipTests install && \
  ./mvnw -pl service/app org.pitest:pitest-maven:mutationCoverage
                                        # mutation score >= 80 (report: service/app/target/pit-reports)
./mvnw -pl service/app generate-sources # regenerate the typed process API after editing a .bpmn
                                        # (also runs automatically on every build)

# BPMN and the running engine (tooling at repo root)
npm ci && npm run lint:bpmn                            # bpmnlint the .bpmn models
npx bpmn guide                                         # read, change, validate or render a model
npx pulse-cli inspect --business-key <applicationId>   # where a running case waits and why
npx pulse-cli status                                   # incidents and jobs at a glance
```

bpmn-cli and pulse-cli are also Claude Code plugins (see `AGENTS.md`). Dependabot ignores them:
bump each one by hand in two places together, its exact version in the root `package.json` and the
`ref` of its marketplace in `.claude/settings.json`. The bpmn-to-code and bpmnlint-rules plugins
follow the versions Dependabot bumps (`bpmn-to-code.version` in `pom.xml`,
`@miragon/bpmnlint-plugin-rules` in the root `package.json`): when one of them moves, bump the `ref`
of its marketplace in `.claude/settings.json` by hand together with it.

## Ground rules

- **Start from an issue.** Every change traces back to one — open an issue (or pick an existing one)
  and agree on the approach *before* you write code, then reference it in the PR (`Closes #123`).
  This keeps substantial changes discussed up front and the history navigable.
- **Read [`AGENTS.md`](AGENTS.md) first.** It is the single source of guidance for humans and AI
  agents alike.
- **Conventional Commits.** Commit messages and PR titles follow
  [Conventional Commits](https://www.conventionalcommits.org/) (`feat:`, `fix:`, `docs:`,
  `refactor:`, `test:`, `chore:`). Write everything in **English**.
- **Keep the gates green.** The architecture (ArchUnit + Checkstyle), contract-drift and mutation (≥ 80)
  gates run in CI on every PR. They are fitness functions, not style guides — a violation fails the
  build. The mutation gate (≥ 80)
  runs nightly, on the domain only.
- **Add tests.** This is a TDD codebase; match the test style to the layer (see `AGENTS.md`).
  On the domain, a test that runs without asserting fails the mutation gate, in the pull request that changes the class or in the nightly run.
- **Changing the API?** Regenerate and commit `openapi/openapi.json` in the same change so the drift
  gate stays green. Regenerate on **JDK 21** (Temurin — the CI toolchain): other JDK majors have been
  observed to alter the exported spec. Service tasks are external-topic `@ProcessEngineWorker` beans —
  never introduce an embedded delegate.
- **Changing the database schema?** Flyway owns it. Add a new forward-only migration
  `V{n}__description.sql` under `service/app/src/main/resources/db/migration/` in the same change as
  the entity edit — never edit an already-applied migration. Hibernate runs `validate`, so a mismatch
  fails startup. A dev database first created by the old `ddl-auto: create` has no Flyway history;
  reset it once with `docker compose -f stack/docker-compose.yml down -v` before running. See
  [ADR-0010](docs/adr/0010-flyway-for-database-migrations.md).

## Before opening a PR

```bash
./mvnw verify
git diff --exit-code openapi/openapi.json    # the API contract must not drift
./mvnw -DskipTests install && \
  ./mvnw -pl service/app org.pitest:pitest-maven:mutationCoverage   # mutation score >= 80
npm ci && npm run lint:bpmn                   # the BPMN models lint clean
```

All of these run in CI on every pull request (JDK 21 / Node 26). Before opening a PR,
sanity-check that a feature is wired end to end across the backend — BPMN element → outbound port →
service → inbound port → REST controller or worker → `openapi.json` → Bruno scenario. The skill
`review-vertical-slice` walks this chain for you.

## Reporting bugs / requesting features

Open an issue. For a process- or contract-related bug, attaching the relevant `.bpmn` model or the
`openapi.json` diff is the fastest path to a fix.
