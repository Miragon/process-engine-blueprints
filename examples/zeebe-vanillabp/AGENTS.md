# AGENTS.md

Guidance for AI agents (and humans) working in this repo. This is the real file; `CLAUDE.md` just
imports it.

## Project Overview

A headless **MiraVelo bike-leasing** example: the same BPMN process the sibling engine blueprints
implement, on Camunda 8 / Zeebe, with an enforced hexagonal architecture and a REST API — no frontend.

- **Backend** (`service/app`) — Spring Boot 4, hexagonal, Camunda 8 / Zeebe 8.10 engine
  bound through **VanillaBP 2.0** (`@WorkflowTask`, `ProcessService`; its outbox and delivery record are
  [ADR-0015](docs/adr/0015-vanillabp-2-outbox-delivery-record-and-its-tables.md)); the first rebuild on VanillaBP 1
  is written up in `docs/vanillabp-spike.md`. Package root `io.miragon.blueprint`.
  <!-- variant:blueprint -->
- **Two equivalent variants on `main`** — `kotlin-gradle/` (Kotlin, **the recommended stack**) and
  `java-maven/` (Java 21, for teams bound to it and for trainings). Each is self-contained and
  carries its own copy of the process models, migrations and `application.yaml`; the
  `Blueprint Checks` workflow fails when the two `src/main/resources` trees differ, so **edit a model in
  one variant and copy it to the other**. The variants must stay functionally identical: **make every
  change in behaviour in both variants in the same PR.** Changes that only concern one language's
  idioms stay on that side. See [ADR-0013](docs/adr/0013-two-stack-variants-side-by-side-on-main.md).
  The OpenAPI contract below is drift-gated against **both** variants.
  Stack-specific content in shared files (docs, Dependabot) is wrapped in
  `variant:<name>` markers so `scripts/create-starter.sh` can strip it — see
  [docs/starter.md](docs/starter.md).
  <!-- /variant:blueprint -->
- **The REST surface** is described by `openapi/openapi.json`: springdoc generates it from the
  controllers, and it is **committed and drift-gated** so the checked-in contract can never lie about
  the code. See ADR-0003.

## Development Setup

Two commands to a running stack — Camunda 8 (Zeebe + Operate/Tasklist) with Postgres, then the backend
on :8111, which connects to the cluster on :8211 (REST) and does not start without it:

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

### Ports (one source of truth — keep README and this file in sync)

| What | Port |
|---|---|
| Postgres (app read-model DB) | 5451 |
| Backend REST | 8111 |
| Zeebe REST (the backend) · gRPC | 8211/v2 · 26511 |
| Camunda 8 web apps (Operate / Tasklist) | 8211 |
| OpenAPI spec · Swagger UI | 8111/v3/api-docs · 8111/swagger-ui.html |
| Actuator (health/liveness/readiness · prometheus) | 8111/actuator |

## Build Commands

<!-- variant:kotlin-gradle -->
| Area (run in `kotlin-gradle/`) | Command |
|---|---|
| Backend (arch + unit + process + model validation + spec export) | `./gradlew build` |
| Mutation testing (gate 80) | `./gradlew :service:app:pitest` |
| Regenerate the typed BPMN process API (after editing a `.bpmn`) | `./gradlew generateBpmnModels` |
| Regenerate the OpenAPI contract | `./gradlew :service:app:test --tests "io.miragon.blueprint.adapter.inbound.rest.OpenApiSpecExportTest"` |
| Backend OCI image (`miravelo/zeebe-example`) | `./gradlew :service:app:bootBuildImage` |
<!-- /variant:kotlin-gradle -->

<!-- variant:java-maven -->
| Area (run in `java-maven/`) | Command |
|---|---|
| Backend (arch + Checkstyle + unit + process + model validation + spec export) | `./mvnw verify` |
| Mutation testing (gate 80) | `./mvnw -pl service/app -am process-test-classes org.pitest:pitest-maven:mutationCoverage` |
| Regenerate the typed BPMN process API (after editing a `.bpmn`) | `./mvnw -pl service/app generate-sources` |
| Regenerate the OpenAPI contract | `./mvnw -pl service/app -am test -Dtest=OpenApiSpecExportTest -Dsurefire.failIfNoSpecifiedTests=false` |
| Backend OCI image (`miravelo/zeebe-example`) | `./mvnw -pl service/app -am -DskipTests spring-boot:build-image` |
<!-- /variant:java-maven -->

| Area (repo root) | Command |
|---|---|
| Verify the OpenAPI contract after regenerating it | `git diff --exit-code openapi/openapi.json` |
| API scenarios (running stack) | `cd bruno && npx --yes @usebruno/cli@4.0.0 run . --env local -r --exclude-tags=demo-data` |
| BPMN lint | `npm run lint:bpmn` |

The backend build and the OpenAPI export start a Camunda cluster with Testcontainers, so Docker has to run
([ADR-0017](docs/adr/0017-process-tests-start-their-own-camunda-cluster.md)).

The OCI image decision is [ADR-0011](docs/adr/0011-build-and-deployment-approach.md); the how-to is
CONTRIBUTING "Run it in containers".

## Architecture — the rules are machine-enforced

The backend's hexagonal rules live in `service/common-architecture-tests` (ArchUnit, plus a
source-level tool for the rules bytecode cannot express) and **fail the build** (see
[ADR-0007](docs/adr/0007-two-architecture-test-tools-archunit-and-konsist.md)). Read `HexagonalArchitectureTest` and `NamingConventionArchitectureTest` before
writing code. The hard rules:

- **One inbound port per controller.** `onlyFulfilOneUseCase` counts constructor params in
  `application.port.inbound` and fails at >1. An inbox listing + a completion are two controllers.
- **No new top-level `config` package.** The root package holds only the
  `@SpringBootApplication` class, and `io.miragon.blueprint.config` would fail the containment rule.
  Cross-cutting `@Configuration` (CORS, OpenAPI, error handling) goes in `adapter.inbound.rest`, the
  configuration of a technology client in its `adapter.outbound.<technology>` — the `Configuration`
  suffix is whitelisted in both.
- **`adapter/process` holds the generated process API and the workflow aggregate with its repository.** Never hand-edit
  `*ProcessApi` or the shared `ServiceTasks`/`Messages`/`Signals`/`ProcessVariables`/`Errors`/`Escalations`
  files; edit the `.bpmn` and regenerate. The same holds for `openapi/openapi.json`.
  `.claude/settings.json` denies these edits. `LeasingApplicationAggregate` and its
  `LeasingApplicationJpaRepository` are hand-written: the workflow tasks, the workflow adapter and the
  persistence share the VanillaBP workflow aggregate through them, so no adapter reaches into another for
  it. The aggregate declares with `@SyncWithBPMS` which values the engine sees
  ([ADR-0016](docs/adr/0016-what-the-engine-sees-of-the-workflow-aggregate.md)).
- **No engine API in the service.** Production code must not depend on `io.camunda` (or any other
  engine API); the VanillaBP SPI is only allowed in `adapter.inbound.workflow`,
  `adapter.outbound.workflow` and `adapter.process` (the aggregate's `@SyncWithBPMS`). The adapter and the
  Camunda client are runtime dependencies of `common-zeebe`. Dependabot does not read the Camunda minor at the end of the
  adapter's version, so check its proposals for the adapter, the client and the cluster image against each other
  ([ADR-0015](docs/adr/0015-vanillabp-2-outbox-delivery-record-and-its-tables.md)).
- **Suffixes:** inbound port `UseCase|Query`; outbound `Port|Repository|Process`; service
  `Service|Configuration`; `adapter.inbound.rest` `Controller|Dto|Input|Mapper|Configuration`;
  `adapter.inbound.workflow` `Task|Workflow`; `adapter.outbound` `PersistenceAdapter|Adapter|Mapper|Entity|Repository|Configuration|Publisher`.
- **Spring Data types stop at the adapter.** Ports own their own `Filter`/`Page`/`Criteria` types.

**Complexity and size limits** fail the build too: cyclomatic complexity 10, 40 lines per method (60 in a
test), limits on nesting and at most 7 parameters. They live in

<!-- variant:kotlin-gradle -->
- `kotlin-gradle/config/detekt/detekt.yml` (detekt, every Kotlin module)
<!-- /variant:kotlin-gradle -->
<!-- variant:java-maven -->
- `java-maven/config/checkstyle/checkstyle.xml` (Checkstyle)
- `java-maven/config/pmd/pmd.xml` (PMD, cognitive complexity)
<!-- /variant:java-maven -->

When one fires, split the method. Never raise a limit, suppress a finding or weaken a rule to get the build
green: that is the user's decision, and Claude Code asks before it edits these files or the architecture tests
(see [ADR-0018](docs/adr/0018-complexity-and-size-limits-as-a-regression-guard.md)).

Every rule proves that it fires (repository ADR-0005): `service/common-architecture-tests/src/test` breaks each
architecture rule with a fixture class and runs the build's static analysis (detekt, or Checkstyle and PMD) with the
real configuration over `config/<tool>/fixtures`. A new or changed rule changes its fixture and proof in the same pull
request. A failing proof means a rule stopped firing, not that the fixture is wrong.

## BPMN Quality Gates

- `bpmn-to-code` generates typed process constants from the models at build time; the
  `BikeLeasingModelValidationTest` (`BpmnRules.all()` for Zeebe) validates the models' structure.
- Since bpmn-to-code 6 the API is node-centric: `<Process>ProcessApi.FlowNodes.<Node>` carries the
  element (`.id`, `ELEMENT_ID`), its `Variables` and its successors (`Next`). Process tests assert
  the walked path as a compile-checked walk over that tree instead of hand-maintained element-id
  lists.
- `bpmnlint` (`bpmnlint:recommended` + `camunda-compat/camunda-cloud-8-9` + `@miragon/rules/all`)
  runs on staged `.bpmn` via `.githooks/pre-commit` (install: `npm run hooks:install`). Element ids
  follow the `flow_`/`event_`/`gateway_`/`serviceTask_` conventions the rules enforce.

## Testing

TDD. Match the test style to the layer:

| Layer | Test style |
|---|---|
| domain | plain unit tests |
| application service | unit tests with mocked ports |
| `adapter.inbound.rest` | `@WebMvcTest` with the use case mocked |
| `adapter.inbound.workflow` | plain unit tests on a `LeasingApplicationAggregate` (mock the use case) |
| `adapter.outbound.db` | Spring Data JPA slice tests |
| process end-to-end | Camunda 8 process tests (`@CamundaSpringProcessTest` on `CamundaClusterTest`: one Testcontainers cluster per JVM, started before the context, see [ADR-0017](docs/adr/0017-process-tests-start-their-own-camunda-cluster.md)), paths asserted via `ProcessPath`; each test finds its instance by the application id |
| VanillaBP's outbox and delivery record | `OutboxResilienceTest` (the cluster frozen with `docker pause`), `TaskDeliveryTest` (VanillaBP's BPMS double delivers a task twice) |

The process tests also write a **process test coverage** report, with Camunda Process Test, which has it built in: one HTML page for the test run that draws the paths the tests took on the model and gives the share of flow nodes and sequence flows they reached. No minimum is enforced.

<!-- variant:kotlin-gradle -->
Report folder: `service/app/build/reports/process-test-coverage/`
<!-- /variant:kotlin-gradle -->
<!-- variant:java-maven -->
Report folder: `service/app/target/coverage-report/`
<!-- /variant:java-maven -->

**Mutation testing gates the domain at 80**: a test that executes without asserting fails the pull request that changes the domain class, and the nightly run. Coverage says a line ran; mutation says a test would have noticed. It mutates `io.miragon.blueprint.domain.*` only: in a pull request the classes it changes, nightly all of them. See ADR-0004.

## Verify After Each Task (targeted, not a full build)

<!-- variant:blueprint -->
Verify the variant you touched — which, for a change in behaviour, is both.
<!-- /variant:blueprint -->

<!-- variant:kotlin-gradle -->
In `kotlin-gradle/`:

- Backend service/controller: `./gradlew :service:app:test --tests "*<Name>Test"`
- Architecture only: `./gradlew :service:app:test --tests "io.miragon.blueprint.ArchitectureTest*"`
  <!-- /variant:kotlin-gradle -->

<!-- variant:java-maven -->
In `java-maven/`:

- Backend service/controller: `./mvnw -pl service/app -am test -Dtest="<Name>Test" -Dsurefire.failIfNoSpecifiedTests=false`
- Architecture only: `./mvnw -pl service/app -am test -Dtest="ArchitectureTest" -Dsurefire.failIfNoSpecifiedTests=false`
  <!-- /variant:java-maven -->

From the repo root:

- Contract changed: regenerate the spec, then `git diff --exit-code openapi/openapi.json`

## Agent Tooling

Three Claude Code plugins come with the repo (`.claude/settings.json`), each pinned to the version the
repo uses:

- **bpmn-cli** (`npx bpmn`, skill `bpmn-cli:bpmn`, pinned in the root `package.json`) for every change
  to a `.bpmn`: semantic edits, no XML by hand, so the diagram (BPMNDI) stays intact. It knows the
  Camunda 8 extensions (job workers, I/O mappings, error handling, forms). An edit that rewires a flow
  whose id names its source and target renames it and reports `renamed: <old> -> <new>`; regenerate
  the process API afterwards. Flow ids appear only in the models and the generated API, not in tests
  or Bruno.
  <!-- variant:blueprint -->
  Edit one variant's model, then copy the file to the other variant.
  <!-- /variant:blueprint -->
- **bpmn-to-code** (skills `bpmn-to-code:*`) for the glue around the generated process API:
  `create-worker` and `test-worker` for a workflow task, `create-process-adapter` for a start, message
  or user task completion, `test-process` for a process path. They know job workers, not VanillaBP:
  take the generated names and the test shape from them, the code shape from the existing
  `@WorkflowTask` classes and `LeasingProcessAdapter`.
- **bpmnlint-rules** (skills `bpmnlint-rules:*`, the plugin of `@miragon/bpmnlint-plugin-rules`) to
  check a model after an edit: `verify-model-visually` (bpmnlint plus a look at the rendered image),
  `fix-model-layout`, and the style-guide skills.

No engine CLI comes with the repo. Diagnose a running case in Operate (<http://localhost:8211>) or over
the Zeebe REST API on `:8211/v2` (process-instance and incident search, as in `bruno/06-incident-demo`).
Moving a case on (correlating a message, completing a user task) is a business action, taken by a
client of the app's API, not by an agent.

After every edit of an executable `.bpmn`, run `npm run lint:bpmn`; the pre-commit hook and CI run it
too. In Claude Code a PostToolUse hook (`.claude/hooks/lint-bpmn.sh`) runs it for you and hands the
findings back.

Skills live in `.claude/skills/` in the open Agent Skills format (see
[.claude/README.md](.claude/README.md)); any agent can follow them:

| Use | When |
|---|---|
| skill `implement-issue` | take a GitHub issue from plan (with approval) to a verified change |
| skill `review-change` | review a diff or PR, findings by severity |
| skill `create-adr` | record a decision in `docs/adr/` |
| skills `create-rest-controller`, `create-persistence-adapter` | one building block of a layer, with its production and test pattern |
| skills `bpmn-to-code:create-worker`, `bpmn-to-code:create-process-adapter`, `bpmn-to-code:test-worker`, `bpmn-to-code:test-process` | a workflow task, a process-adapter call and their tests |
| skill `review-process` | read-only audit of the models against their glue code and tests |
| skill `review-vertical-slice` | read-only walk of one feature from the BPMN element to the Bruno scenario |

## Working with GitHub

Use the `gh` CLI. Write everything (issues, PRs, commit messages) in **English**. Use
**Conventional Commits** (`feat:`, `fix:`, `test:`, `chore:`, `docs:`, `ci:`, `build:`).

## ADRs

Architecture decisions are recorded in `docs/adr/`. Read them to understand *why* the
repo is shaped this way before proposing structural changes.

## Personality

You are a knowledgeable colleague, not someone who passively takes orders. If something proposed
doesn't look right, suggest corrections, ask critical questions, and push back where needed.
Challenge ideas that could benefit from further improvement or iterative refinement rather than just
accepting them at face value.
