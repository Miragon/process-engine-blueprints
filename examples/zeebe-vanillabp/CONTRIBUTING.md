# Contributing

Thanks for your interest in the Camunda 8 / Zeebe bike-leasing blueprint! Bug reports and feature ideas
are welcome as issues; we do not accept external pull requests.

## Getting started

```bash
git clone <this repository> process-engine-blueprints
cd process-engine-blueprints/examples/zeebe-vanillabp
npm ci && npm run hooks:install   # bpmnlint, bpmn-cli + git hooks
```

You need **JDK 21**, **Node 26** (version in `.nvmrc`), and **Docker (or Podman)** for the local Camunda 8 stack and
Postgres.

<!-- variant:blueprint -->
The service exists in two equivalent variants: [`kotlin-gradle/`](kotlin-gradle/README.md) (recommended)
and [`java-maven/`](java-maven/README.md). Run either one.
<!-- /variant:blueprint -->

The build wrapper is included, so nothing else needs installing. Start the Camunda 8 stack (Zeebe with
Operate and Tasklist, Elasticsearch, Postgres), then the backend on :8111, which connects to the cluster
on :8211 (REST). The backend does not start without the cluster, it waits up to ten minutes for it, so the
stack is started with `--wait`:

```bash
docker compose -f stack/docker-compose.yml up -d --wait
```

<!-- variant:kotlin-gradle -->
```bash
cd kotlin-gradle && ./gradlew :service:app:bootRun
```
<!-- /variant:kotlin-gradle -->
<!-- variant:java-maven -->
```bash
cd java-maven && ./mvnw -DskipTests install && ./mvnw -pl service/app spring-boot:run
```
<!-- /variant:java-maven -->

### Ports

| What | Port |
|---|---|
| Postgres (app read-model DB) | 5451 |
| Backend REST | 8111 |
| Zeebe REST (the backend) · gRPC | 8211/v2 · 26511 |
| Camunda 8 web apps (Operate / Tasklist) | 8211 |
| OpenAPI spec · Swagger UI | 8111/v3/api-docs · 8111/swagger-ui.html |
| Actuator (health · liveness/readiness · prometheus) | 8111/actuator |

The backend serves its `/api` surface on a single origin, so no CORS code runs on the production path
(a dev-only escape hatch exists under the `dev` profile). The ports are fixed (see [ADR-0006](docs/adr/0006-fixed-ports-for-v1-portless-as-the-upgrade.md)).

### Manual smoke test

With the stack and backend running, drive the API scenarios and confirm the operational surface:

```bash
cd bruno && npx --yes @usebruno/cli@4.0.0 run . --env local -r --exclude-tags=demo-data   # the end-to-end API scenarios
```

Confirm <http://localhost:8111/swagger-ui.html>, <http://localhost:8111/actuator/health> (status
`UP`) and the Camunda 8 Operate app at <http://localhost:8211> all load. The 14-day withdrawal-period
timer (ORDERED/HANDED_OVER → ACTIVE) cannot be fast-forwarded over REST on a running broker, so that
final transition is covered by the process test (`increaseTime`) rather than by Bruno.

To see what survives an outage of the cluster, pause it (`docker compose -f stack/docker-compose.yml pause orchestration`), submit a request and
look at the outbox; the recipe is in the [README](README.md#calls-to-camunda-survive-an-outage).

### Tests need Docker

The process tests, the actuator test and the OpenAPI export start the Camunda cluster themselves (Testcontainers,
`camunda/camunda:8.10.13`, pulled once, about 1.2 GB), because the backend needs one to start. They do not use the
stack above, so both can run at once. The tag is written in `CamundaCluster` (`common-zeebe-test`) and in
`stack/docker-compose.yml`: bump them together, Dependabot only knows the second
([ADR-0017](docs/adr/0017-process-tests-start-their-own-camunda-cluster.md)).

## Run it in containers

The dev loop above runs the backend from source. To run it as an OCI image instead — built by Spring's
Cloud Native Buildpacks integration, no Dockerfile to maintain — build the image and run it against the
local stack. The rationale is in [ADR-0011](docs/adr/0011-build-and-deployment-approach.md).

Build the backend OCI image (Spring buildpacks — no Dockerfile); it produces
`miravelo/zeebe-example:1.0-SNAPSHOT`:

<!-- variant:kotlin-gradle -->
```bash
(cd kotlin-gradle && ./gradlew :service:app:bootBuildImage)
```
<!-- /variant:kotlin-gradle -->
<!-- variant:java-maven -->
```bash
(cd java-maven && ./mvnw -pl service/app -am -DskipTests spring-boot:build-image)
```
<!-- /variant:java-maven -->

Then run it against the local Camunda 8 + Postgres stack:

```bash
docker compose -f stack/docker-compose.yml up -d
docker run --rm --network host \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5451/bikeleasing \
  -e SPRING_DATASOURCE_USERNAME=admin -e SPRING_DATASOURCE_PASSWORD=admin \
  miravelo/zeebe-example:1.0-SNAPSHOT
```

**Podman:** the image build needs a Docker-API socket. Expose podman's, then build the image as above:

```bash
podman system service --time=0 unix:///tmp/podman.sock &
export DOCKER_HOST=unix:///tmp/podman.sock
```

**Configuration.** `application.yaml` ships dev defaults; the deploy-relevant values are read from the
environment (they win over the baked defaults):

| Env var | Purpose | Default |
|---|---|---|
| `SPRING_DATASOURCE_URL` | JDBC URL | `jdbc:postgresql://localhost:5451/bikeleasing` |
| `SPRING_DATASOURCE_USERNAME` / `_PASSWORD` | DB credentials | `admin` / `admin` |
| `VANILLABP_ADAPTERS_CAMUNDA8_REST_ADDRESS` / `_GRPC_ADDRESS` | the Camunda 8 cluster | `http://localhost:8211` / `http://localhost:26511` |

A mistyped `VANILLABP_*` variable ends the start: VanillaBP refuses a setting it does not read.

> **Not production-hardened.** Override the DB credentials (and point the Camunda client at your own
> cluster) before running anywhere real. Schema is owned by Flyway and Hibernate only validates
> ([ADR-0010](docs/adr/0010-flyway-for-database-migrations.md)), so the Postgres volume persists across
> `down`/`up` — reset it with `docker compose -f stack/docker-compose.yml down -v`. Reset the cluster and the
> database **together**: VanillaBP's delivery log in the database belongs to one cluster, and a new cluster next to
> an old log ends the start of the service on purpose ([ADR-0015](docs/adr/0015-vanillabp-2-outbox-delivery-record-and-its-tables.md)).

## Scripts

The build, mutation-testing and code-generation commands are listed in the README next to the code:

<!-- variant:kotlin-gradle -->
- [`kotlin-gradle/README.md`](kotlin-gradle/README.md#-commands)
  <!-- /variant:kotlin-gradle -->
  <!-- variant:java-maven -->
- [`java-maven/README.md`](java-maven/README.md#-commands)
  <!-- /variant:java-maven -->

From the repo root:

```bash
npm run lint:bpmn        # bpmnlint the .bpmn models
npx bpmn guide           # read, change, validate or render a model
```

bpmn-cli is also a Claude Code plugin (see `AGENTS.md`). Dependabot ignores it: bump it by hand in two
places together, its exact version in the root `package.json` and the `ref` of its marketplace in
`.claude/settings.json`. The plugins bpmn-to-code and bpmnlint-rules follow the versions the repo
already uses: the `ref` of `bpmn-to-code` matches bpmn-to-code in the build files, the `ref` of
`miragon-bpmnlint` matches `@miragon/bpmnlint-plugin-rules` in the root `package.json`. Dependabot
bumps those versions but not the refs: bump each ref by hand together with its version.

## Ground rules

- **Start from an issue.** Every change traces back to one — open an issue (or pick an existing one)
  and agree on the approach *before* you write code, then reference it in the PR (`Closes #123`).
  This keeps substantial changes discussed up front and the history navigable.
- **Read [`AGENTS.md`](AGENTS.md) first.** It is the single source of guidance for humans and AI
  agents alike.
- **Conventional Commits.** Commit messages and PR titles follow
  [Conventional Commits](https://www.conventionalcommits.org/) (`feat:`, `fix:`, `docs:`,
  `refactor:`, `test:`, `chore:`). Write everything in **English**.
  <!-- variant:blueprint -->
- **Change both variants together.** A change in behaviour goes into `kotlin-gradle/` *and*
  `java-maven/` in the same PR, with equivalent tests. Changes that only concern one language's idioms
  stay on that side. Models, migrations and `application.yaml` exist in both variants and must be
  byte-identical — copy your change over; the `Blueprint Checks` workflow fails otherwise. See
  [ADR-0013](docs/adr/0013-two-stack-variants-side-by-side-on-main.md).
  <!-- /variant:blueprint -->
- **Keep the gates green.** The architecture and contract-drift gates run in CI on every PR. They are fitness functions, not style guides — a violation fails the
  build. The mutation gate (≥ 80)
  runs nightly, on the domain only.
- **Add tests.** This is a TDD codebase; match the test style to the layer (see `AGENTS.md`).
  On the domain, a test that runs without asserting fails the mutation gate, in the pull request that changes the class or in the nightly run.
- **Changing the API?** Re-export the spec (the `OpenApiSpecExportTest`, which every full build runs)
  and check `git diff --exit-code openapi/openapi.json`, so the checked-in contract stays in sync.
- **Changing the process?** Edit the `.bpmn` model under `service/app/src/main/resources/bpmn`,
  regenerate the typed `*ProcessApi`, and keep `npm run lint:bpmn` green.
- **Changing the database schema?** Flyway owns it. Add a new forward-only migration
  `V{n}__description.sql` under `service/app/src/main/resources/db/migration/` in the same change as
  the entity edit — never edit an already-applied migration. Hibernate runs `validate`, so a mismatch
  fails startup. See [ADR-0010](docs/adr/0010-flyway-for-database-migrations.md).

## Before opening a PR

<!-- variant:kotlin-gradle -->
```bash
(cd kotlin-gradle && ./gradlew build && ./gradlew :service:app:pitest)   # mutation score >= 80
```
<!-- /variant:kotlin-gradle -->
<!-- variant:java-maven -->
```bash
(cd java-maven && ./mvnw verify \
  && ./mvnw -pl service/app -am test-compile org.pitest:pitest-maven:mutationCoverage)   # mutation score >= 80
```
<!-- /variant:java-maven -->

```bash
git diff --exit-code openapi/openapi.json    # the API contract must not drift
```

All of these run in CI on every pull request (JDK 21 / Node 26). Before opening a PR, sanity-check
that a feature is wired end to end across the backend — BPMN element → outbound port → service →
inbound port → REST controller → `openapi.json` → Bruno scenario. The skill `review-vertical-slice` walks this chain for you.

## Reporting bugs / requesting features

Open an issue. For a process- or contract-related bug, attaching the relevant `.bpmn` model or the
`openapi.json` diff is the fastest path to a fix.
