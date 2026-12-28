# AGENTS.md

Guidance for AI agents (and humans) working in this repo. This is the real file; `CLAUDE.md` just
imports it (see [ADR-0005](docs/adr/0005-agents-md-as-the-single-source.md)).

## Project Overview

A **MiraVelo bike-leasing** example implemented against a **remote** Operaton engine: the BPMN process
the sibling engine blueprints implement, split across two Spring Boot apps and with an enforced
hexagonal architecture in the worker. There is **no frontend** — this is a headless
remote/external-task blueprint.

- **Engine host** (`service/engine-service`) — a generic, model-agnostic Operaton 2.1 engine host
  on **:8207** (`/engine-rest` + Cockpit/Tasklist). It deploys no model; it only hosts the in-engine
  execution/task listener beans. Package root `io.miragon.blueprint`.
- **Worker** (`service/example-service`) — Spring Boot 4, hexagonal, on **:8107**. It owns the domain,
  use cases and adapters, **owns and deploys** the BPMN/DMN models, and drives the remote engine
  through the generated REST client. Service tasks are `camunda:type="external"`; the worker
  subscribes to their topics (`bikeLeasing.<task>`) via external-task workers under
  `adapter/inbound/operaton`. Package root `io.miragon.blueprint`.
- **Generated engine client** (`service/common-operaton-client`) — a typed `/engine-rest` client
  generated from Operaton's official OpenAPI spec, pinned to the engine version so the two never
  drift. The worker uses it instead of hand-written HTTP calls.
- **Shared architecture tests** (`service/common-architecture-tests`) — the rule suite the worker wires
  in (see [ADR-0007](docs/adr/0007-two-architecture-test-tools-archunit-and-konsist.md)).
  <!-- variant:blueprint -->
- **Two equivalent variants on `main`** — `kotlin-gradle/` (Kotlin, **the recommended stack**) and
  `java-maven/` (Java 21, for teams bound to it and for trainings). Each is self-contained and
  carries its own copy of the process models, migrations and `application.yaml`; the
  `Blueprint Checks` workflow fails when the `src/main/resources` trees differ, so **edit a model in
  one variant and copy it to the other**. The variants must stay functionally identical: **make every
  change in behaviour in both variants in the same PR.** Changes that only concern one language's
  idioms stay on that side. See [ADR-0014](docs/adr/0014-two-stack-variants-side-by-side-on-main.md).
  The OpenAPI contract below is drift-gated against **both** variants.
  Stack-specific content in shared files (docs, Dependabot) is wrapped in
  `variant:<name>` markers so `scripts/create-starter.sh` can strip it — see
  [docs/starter.md](docs/starter.md).
  <!-- /variant:blueprint -->
- **The worker's own API** is `openapi/openapi.json`: springdoc generates it from the controllers, it
  is **committed and drift-gated** (a test regenerates it during the build). See
  [ADR-0003](docs/adr/0003-openapi-as-the-checked-in-contract.md).

## Repository Map

<!-- variant:kotlin-gradle variant:nested -->
- `kotlin-gradle/` — both apps in Kotlin, built with Gradle
  <!-- /variant:kotlin-gradle -->
  <!-- variant:java-maven variant:nested -->
- `java-maven/` — both apps in Java 21, built with Maven
  <!-- /variant:java-maven -->

The build:

```
service/
  common-architecture-tests/   reusable architecture rule suite
  common-operaton-client/      generated Operaton /engine-rest client
  engine-service/              Operaton engine host (:8207), hosts the in-engine listeners
  example-service/             the worker (:8107, hexagonal), owns and deploys the models
    adapter/inbound/rest        domain REST controllers + OpenAPI / problem-details config
    adapter/inbound/operaton    external-task workers (subscribe to the BPMN topics)
    adapter/outbound/engine     deploys the model + drives the remote engine through a transactional outbox (generated client)
    adapter/outbound/db         JPA persistence (leasing applications + bike portfolio)
    adapter/outbound/…          simulated dealer / contract / insurance / notification adapters
    adapter/process             generated *ProcessApi (bpmn-to-code)
    application/{port,service}  use-case ports and their services
    domain/{leasing,bike}       pure domain model
    resources/{bpmn,dmn}        the process models
    resources/db/migration      Flyway versioned schema migrations
```

Around it:

```
bruno/                         REST scenarios (happy-path / escalation / abort / not-solvent / …)
openapi/                       the checked-in, drift-gated OpenAPI contract (openapi.json)
docs/                          Architecture Decision Records + diagrams
stack/                         Postgres dev stack (docker compose)
.github/                       pre-merge + nightly pipelines + Dependabot
.githooks/                     pre-commit hook (bpmnlint on staged .bpmn)
.claude/                       skills (incl. the review skills), Claude Code guards on generated files, hook, plugins
.pulse-cli.json                pulse-cli's engine profile: the local engine host on :8207
scripts/create-starter.sh      strips the repo down to one variant (docs/starter.md)
package.json / .bpmnlintrc     root-level bpmnlint config, bpmn-cli, pulse-cli + git-hook installer
```

## Development Setup

The remote topology is three processes — Postgres, then the engine host, then the worker (the worker
deploys its process into the engine at start-up, so the engine must be up first):

```bash
docker compose -f stack/docker-compose.yml up -d    # Postgres (creates bikeleasing_engine + bikeleasing_app)
```

<!-- variant:kotlin-gradle -->
```bash
cd kotlin-gradle && ./gradlew :service:engine-service:bootRun     # engine host + Cockpit on :8207
cd kotlin-gradle && ./gradlew :service:example-service:bootRun    # worker on :8107
```
<!-- /variant:kotlin-gradle -->
<!-- variant:java-maven -->
```bash
cd java-maven && ./mvnw -DskipTests install                       # once: the shared modules
cd java-maven && ./mvnw -pl service/engine-service spring-boot:run     # engine host + Cockpit on :8207
cd java-maven && ./mvnw -pl service/example-service spring-boot:run    # worker on :8107
```
<!-- /variant:java-maven -->

### Ports (one source of truth — keep README and this file in sync)

| What | Port |
|---|---|
| Postgres (`bikeleasing_engine`, `bikeleasing_app`) | 5447 |
| Engine host (`/engine-rest`) | 8207 |
| Operaton Cockpit / webapps | 8207/operaton (admin/admin) |
| Worker REST · OpenAPI spec · Swagger UI | 8107/api · 8107/v3/api-docs · 8107/swagger-ui.html |
| Worker actuator (health/liveness/readiness · prometheus) | 8107/actuator |

The ports are fixed
(see [ADR-0006](docs/adr/0006-fixed-ports-for-v1-portless-as-the-upgrade.md)).

## Build Commands

<!-- variant:kotlin-gradle -->
| Area (run in `kotlin-gradle/`) | Command |
|---|---|
| Everything (arch + unit + process + model validation + spec export, all modules) | `./gradlew build` |
| Worker mutation testing (gate 80) | `./gradlew :service:example-service:pitest` |
| Regenerate the typed BPMN process API (after editing a `.bpmn`) | `./gradlew generateBpmnModels` |
| Regenerate the worker's OpenAPI contract | `./gradlew :service:example-service:test --tests "io.miragon.blueprint.adapter.inbound.rest.OpenApiSpecExportTest"` |
| Worker OCI image (`miravelo/example-service`) | `./gradlew :service:example-service:bootBuildImage` |
<!-- /variant:kotlin-gradle -->

<!-- variant:java-maven -->
| Area (run in `java-maven/`) | Command |
|---|---|
| Everything (arch + Checkstyle + unit + process + model validation + spec export, all modules) | `./mvnw verify` |
| Worker mutation testing (gate 80) | `./mvnw -pl service/example-service -am process-test-classes org.pitest:pitest-maven:mutationCoverage` |
| Regenerate the typed BPMN process API (after editing a `.bpmn`) | `./mvnw -pl service/example-service generate-sources` |
| Regenerate the worker's OpenAPI contract | `./mvnw -pl service/example-service -am test -Dtest=OpenApiSpecExportTest -Dsurefire.failIfNoSpecifiedTests=false` |
| Worker OCI image (`miravelo/example-service`) | `./mvnw -pl service/example-service -am -DskipTests spring-boot:build-image` |
<!-- /variant:java-maven -->

| Area (repo root) | Command |
|---|---|
| Verify the OpenAPI contract after regenerating it | `git diff --exit-code openapi/openapi.json` |
| End-to-end scenarios against a running stack (Bruno) | `cd bruno && npx --yes @usebruno/cli@4.0.0 run . --env local -r --exclude-tags=demo-data` — **pin the CLI version** (sandbox capabilities shift between majors; see [ADR-0012](docs/adr/0012-polling-for-eventual-consistency-in-e2e-tests.md)) |
| BPMN lint | `npm run lint:bpmn` |

The OCI image decision is [ADR-0011](docs/adr/0011-build-and-deployment-approach.md); the how-to is
CONTRIBUTING "Run it in containers".

## Architecture — the rules are machine-enforced

The worker's hexagonal rules live in `service/common-architecture-tests` (ArchUnit, plus a
source-level tool for the rules bytecode cannot express) and **fail the build**. Read
`HexagonalArchitectureTest` and `NamingConventionArchitectureTest` before writing code. The hard rules:

- **One inbound port per controller/worker.** `onlyFulfilOneUseCase` counts constructor params in
  `application.port.inbound` and fails at >1.
- **No new top-level `config` package** in the worker. The root package holds only the
  `@SpringBootApplication` class, and `io.miragon.blueprint.config` would fail the containment rule.
  Cross-cutting `@Configuration` (CORS, OpenAPI, error handling) goes in `adapter.inbound.rest`, the
  configuration of a technology client in its `adapter.outbound.<technology>` — the `Configuration`
  suffix is whitelisted in both.
- **The `adapter.process` package is generated.** Never hand-edit `*ProcessApi` or the shared
  `ServiceTasks`/`Messages`/`Signals`/`ProcessVariables`/`Errors`/`Escalations` files; edit the `.bpmn` and
  regenerate. The same holds for `openapi/openapi.json`. `.claude/settings.json` denies these edits.
- **Suffixes:** inbound port `UseCase|Query`; outbound `Port|Repository|Process`; service
  `Service|Configuration`; `adapter.inbound.rest` `Controller|Dto|Input|Mapper|Configuration`;
  `adapter.outbound` `PersistenceAdapter|Adapter|Mapper|Entity|Repository|Configuration|Publisher`.
- **Spring Data types stop at the adapter.** Ports own their own `Filter`/`Page`/`Criteria` types.
- **External-task workers** live under `adapter/inbound/operaton`, subscribe by topic, and extend
  `BaseExternalTaskWorker`. They are inbound adapters — the same one-use-case rule applies.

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
(see [ADR-0016](docs/adr/0016-complexity-and-size-limits-as-a-regression-guard.md)).

Every rule proves that it fires (repository ADR-0005): `service/common-architecture-tests/src/test` breaks each
architecture rule with a fixture class and runs the build's static analysis (detekt, or Checkstyle and PMD) with the
real configuration over `config/<tool>/fixtures`; the model rule is proven on a model in the test resources, in the
package of its test, which the engine never deploys: it deploys only from `bpmn/` and `dmn/`. A new or changed rule
changes its fixture and proof in the same pull request. A failing proof means a rule stopped firing, not that the
fixture is wrong.

## BPMN Quality Gates

- The worker **owns** the `.bpmn`/`.dmn` models under
  `service/example-service/src/main/resources` and deploys them into the remote engine at start-up. If
  the engine is not reachable, the worker fails to start.
- The engine host deploys **no** model: no `.bpmn`/`.dmn` in its resources and an empty
  `operaton.bpm.deployment-resource-pattern`. `EngineServiceDeploysNoModelsTest` in `service/engine-service`
  guards both; when it fails, move the model to the worker instead of loosening the test.
- `bpmn-to-code` generates typed process constants from the models. Since bpmn-to-code 6 the API is
  node-centric: `<Process>ProcessApi.FlowNodes.<Node>` carries the element (`ELEMENT_ID`), its
  `Variables` and its successors, and topics, messages and variable names live in shared files
  (`ServiceTasks`, `Messages`, `ProcessVariables`). Process tests assert the walked path as a
  compile-checked path instead of hand-maintained element-id lists.
- `bpmn-to-code-testing` validates the models structurally at build time — including a custom rule
  that every service task must be an **external task with a topic**.
- `bpmnlint` runs on staged `.bpmn` via `.githooks/pre-commit` (install: `npm run hooks:install`).

## Testing

TDD. Match the test style to the layer:

| Layer | Test style |
|---|---|
| domain | plain unit tests |
| application service | unit tests with mocked ports |
| `adapter.inbound.rest` | `@WebMvcTest` with the use case mocked |
| `adapter.inbound.operaton` (external-task workers) | direct unit tests with the use case mocked |
| `adapter.outbound.db` | `@DataJpaTest` |
| `adapter.outbound.engine` (remote client) | against the wire format or the mocked generated client |
| process end-to-end | Operaton process tests (`operaton-bpm-assert`, in-memory engine) with the real external-task workers and mocked use cases |

**Mutation testing gates the domain at 80**: a test that executes without asserting fails the pull request that changes the domain class, and the nightly run. Coverage
says a line ran; mutation says a test would have noticed. It mutates `io.miragon.blueprint.domain.*` only: in a pull request the classes it changes, nightly all of them. See
[ADR-0004](docs/adr/0004-mutation-testing-as-a-blocking-pr-gate.md).

## Verify After Each Task (targeted, not a full build)

<!-- variant:blueprint -->
Verify the variant you touched — which, for a change in behaviour, is both.
<!-- /variant:blueprint -->

<!-- variant:kotlin-gradle -->
In `kotlin-gradle/`:

- Worker service/controller: `./gradlew :service:example-service:test --tests "*<Name>Test"`
- Architecture only: `./gradlew :service:example-service:test --tests "io.miragon.blueprint.ArchitectureTest*"`
  <!-- /variant:kotlin-gradle -->

<!-- variant:java-maven -->
In `java-maven/`:

- Worker service/controller: `./mvnw -pl service/example-service -am test -Dtest="<Name>Test" -Dsurefire.failIfNoSpecifiedTests=false`
- Architecture only: `./mvnw -pl service/example-service -am test -Dtest="ArchitectureTest" -Dsurefire.failIfNoSpecifiedTests=false`
  <!-- /variant:java-maven -->

From the repo root:

- Contract changed: regenerate the spec, then `git diff --exit-code openapi/openapi.json`
- Process changed: regenerate the process API, then the `adapter.process.*` tests

## Agent Tooling

Four Claude Code plugins come pinned in `.claude/settings.json`; the two CLIs are also pinned in the
root `package.json`:

- **bpmn-cli** (`npx bpmn`, skill `bpmn-cli:bpmn`) for every change to a `.bpmn`: semantic edits, no
  XML by hand, so the diagram (BPMNDI) stays intact. An edit that rewires a flow whose id names its
  source and target renames it and reports `renamed: <old> -> <new>`; regenerate the process API
  afterwards. Flow ids appear only in the models and the generated API, not in tests or Bruno.
  <!-- variant:blueprint -->
  Edit one variant's model, then copy the file to the other variant.
  <!-- /variant:blueprint -->
- **pulse-cli** (`npx pulse-cli`, skill `pulse-cli:pulse-cli`, `/pulse-cli:status`) for the engine host
  on :8207, via `.pulse-cli.json`. Run `npx pulse-cli guide` before using it. It reads and repairs
  (`inspect --business-key <applicationId>`, `status`, `incident`, history, `retry`). It never
  deploys: the worker deploys the models from its classpath at start-up, and a hand deploy is a
  version the generated process API does not know. It never moves a case either (correlating a
  message, completing a user task): that is a business action, taken by a client of the worker's API,
  not by an agent.
- **bpmn-to-code** (skills `bpmn-to-code:*`) for the glue around the generated process API:
  `bpmn-to-code:create-worker` and `bpmn-to-code:test-worker` for an external-task worker,
  `bpmn-to-code:create-process-adapter` for a message or user task the worker drives,
  `bpmn-to-code:test-process` for a process test. The agent `bpmn-to-code:process-reviewer` audits a
  model against its code.
- **bpmnlint-rules** (skills `bpmnlint-rules:*`) for the modelling style: `fix-model-layout` and
  `verify-model-visually` after an edit; `validate-bpmn-style` needs a `BPMN_STYLE_GUIDE.md`, which
  this repo does not have yet (`build-bpmn-styleguide` writes one).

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
| skill `review-process` | read-only audit of the models against their workers, adapters and tests |
| skill `review-vertical-slice` | read-only walk of one feature from the BPMN element to the Bruno scenario |

## Working with GitHub

Use the `gh` CLI. Write everything (issues, PRs, commit messages) in **English**. Use
**Conventional Commits** (`feat:`, `fix:`, `test:`, `chore:`, `docs:`, `ci:`, `build:`).

## ADRs

Architecture decisions are recorded in `docs/adr/`. Read them to understand *why* the repo is shaped
this way before proposing structural changes.

## Personality

You are a knowledgeable colleague, not someone who passively takes orders. If something proposed
doesn't look right, suggest corrections, ask critical questions, and push back where needed.
Challenge ideas that could benefit from further improvement or iterative refinement rather than just
accepting them at face value.
