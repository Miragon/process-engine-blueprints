# AGENTS.md

Guidance for AI agents (and humans) working in this repo. This is the real file; `CLAUDE.md` just
imports it.

## Project Overview

A headless **MiraVelo bike-leasing** example: one complete, runnable BPMN process automated with an
Operaton embedded engine, driven through the **process-engine-api** (bpm-crafters) abstraction, with
an architecture enforced by tests.

- **Backend** (`service/app`) — Java 21 / Spring Boot 4, hexagonal, Operaton 2.1.3 embedded engine.
  Package root `io.miragon.blueprint`.
- **Process-engine-api, not embedded delegates** — BPMN service tasks are `camunda:type="external"`
  topics consumed by `@ProcessEngineWorker` beans in `adapter/inbound/operaton`; the engine is driven
  (start / correlate / complete) through `dev.bpmcrafters.processengineapi` in `adapter/outbound/operaton`.
  There are **no** `JavaDelegate`/`ExecutionListener`/`TaskListener` and no `camunda:delegateExpression`.
- **The API contract** is `openapi/openapi.json`: springdoc generates it from the controllers, it is
  **committed and drift-gated** in CI so any REST change is caught. See ADR-0003.

## Development Setup

Two commands to a running backend:

```bash
docker compose -f stack/docker-compose.yml up -d   # Postgres
./mvnw -pl service/app spring-boot:run             # backend + embedded engine on :8106
```

On a **fresh clone** (or after changing `common-architecture-tests`), run `./mvnw -DskipTests
install` once first — module-scoped commands resolve the arch-tests jar from the local Maven
repository.

### Ports (one source of truth — keep README and this file in sync)

| What | Port |
|---|---|
| Postgres | 5446 |
| Backend (REST + engine-rest) | 8106 |
| Operaton Cockpit / webapps | 8106/operaton (admin/admin) |
| OpenAPI spec · Swagger UI | 8106/v3/api-docs · 8106/swagger-ui.html |
| Actuator (health/liveness/readiness · prometheus) | 8106/actuator |

## Build Commands

| Area | Command |
|---|---|
| Backend (arch + unit + process + model validation + spec export) | `./mvnw verify` |
| Mutation testing (gate 80) | `./mvnw -DskipTests install && ./mvnw -pl service/app org.pitest:pitest-maven:mutationCoverage` — report under `service/app/target/pit-reports` |
| Regenerate the typed BPMN process API (after editing a `.bpmn`) | `./mvnw -pl service/app generate-sources` (also runs automatically on every build) |
| Regenerate + verify the OpenAPI contract | `./mvnw -pl service/app -am test -Dtest=OpenApiSpecExportTest` then `git diff --exit-code openapi/openapi.json` |
| API scenarios (running stack) | `cd bruno && npx --yes @usebruno/cli@4.0.0 run . --env local -r --exclude-tags=demo-data` |
| BPMN lint | `npm ci && npm run lint:bpmn` |
| Backend OCI image | `./mvnw -DskipTests install && ./mvnw -pl service/app spring-boot:build-image -DskipTests` — [ADR-0011](docs/adr/0011-build-and-deployment-approach.md), CONTRIBUTING "Run it in containers" |

## Architecture — the rules are machine-enforced

The hexagonal rules live in `service/common-architecture-tests` (ArchUnit, bytecode) and **fail the
build**; the source-level rules (one top-level class per file, no star imports) are enforced by
Checkstyle (`checkstyle.xml` at the repo root, runs at the `validate` phase inside `./mvnw verify`) —
see ADR-0014. Read `HexagonalArchitectureTest.java` and `NamingConventionArchitectureTest.java`
before writing code. The hard rules:

- **One inbound port per controller.** `onlyFulfilOneUseCase` counts constructor params in
  `application.port.inbound` and fails at >1. An inbox listing + a completion are two controllers.
- **No new top-level `config` package.** The root package holds only the
  `@SpringBootApplication` class, and `io.miragon.blueprint.config` would fail the containment rule.
  Cross-cutting `@Configuration` (CORS, OpenAPI, error handling) goes in `adapter.inbound.rest`, the
  configuration of a technology client in its `adapter.outbound.<technology>` — the `Configuration`
  suffix is whitelisted in both.
- **`adapter/process` is generated.** Never hand-edit `*ProcessApi.java` or the shared
  `ServiceTasks`/`Messages`/`Signals`/`ProcessVariables`/`Errors`/`Escalations` files; edit the `.bpmn` and re-run
  `./mvnw -pl service/app generate-sources`. The same holds for `openapi/openapi.json`.
  `.claude/settings.json` denies these edits, and CI fails when the committed files are stale.
- **Service tasks are external topics.** A custom model rule (`ServiceTaskExternalTopicRule`) requires
  every service task to be an external task with a topic — no embedded delegates. The trade-offs
  behind this are written up in [`docs/execution-and-task-listeners.md`](docs/execution-and-task-listeners.md).
- **Workers complete their task in their own transaction.** Every `@ProcessEngineWorker` is `@Transactional`, and
  `complete-tasks-before-commit` (`application.yaml`) completes its task before that transaction commits, so the
  work and the completion commit or roll back together. A worker whose task can end in a BPMN error completes the
  task itself (`autoComplete = false`, `ServiceTaskCompletionApi`) instead of throwing, see `OrderBikeWorker`.
  `ArchitectureTest` allows `@Transactional` in `adapter.inbound.operaton` for this reason, see
  [ADR-0017](docs/adr/0017-workers-and-engine-commands-share-the-transaction.md).
- **Suffixes:** inbound port `UseCase|Query`; outbound `Port|Repository|Process`; service
  `Service|Configuration`; `adapter.inbound.rest` `Controller|Dto|Input|Mapper|Configuration`;
  `adapter.outbound` `PersistenceAdapter|Adapter|Mapper|Entity|Repository|Configuration|Publisher`.
- **Spring Data types stop at the adapter.** Ports own their own `Filter`/`Page`/`Criteria` types.
- **Engine types stay in the engine adapters.** `ArchitectureTest.EngineBoundary` names the engine's
  packages and the adapters allowed to use them. An engine exception the rest of the service must react
  to is translated in the adapter, for example into `NoSuchElementException` (→ 409).

**Complexity and size limits** fail the build too: cyclomatic complexity 10, 40 lines per method (60 in a
test), limits on nesting and at most 7 parameters. They live in `checkstyle.xml` at the repository root
(Checkstyle) and `config/pmd/pmd.xml` (PMD, cognitive complexity). When one fires, split the method. Never raise
a limit, suppress a finding or weaken a rule to get the build green: that is the user's decision, and Claude Code
asks before it edits these files or the architecture tests (see
[ADR-0016](docs/adr/0016-complexity-and-size-limits-as-a-regression-guard.md)).

Every rule proves that it fires (repository ADR-0005): `service/common-architecture-tests/src/test` breaks each
architecture rule with a fixture class and runs the build's static analysis (detekt, or Checkstyle and PMD) with the
real configuration over `config/<tool>/fixtures`; the model rule is proven on a model in the test resources, in the
package of its test, which the engine never deploys: it deploys only from `bpmn/` and `dmn/`. A new or changed rule
changes its fixture and proof in the same pull request. A failing proof means a rule stopped firing, not that the
fixture is wrong.

## BPMN Quality Gates

- `bpmn-to-code` generates typed process constants from the models at build time; a custom model
  test requires every service task to be an external task with a topic.
- Since bpmn-to-code 6 the API is node-centric: `<Process>ProcessApi.FlowNodes.<Node>` carries the
  element (`ELEMENT_ID`, `INSTANCE`), its `Variables` and its successors (`Next`).
- `bpmnlint` tooling lives at the **repo root** (`package.json`, `.bpmnlintrc`): `npm ci && npm run
  lint:bpmn`. It also runs on staged `.bpmn` via `.githooks/pre-commit` (install: `npm run hooks:install`).

## Testing

TDD. Match the test style to the layer:

| Layer | Test style |
|---|---|
| domain | plain unit tests |
| application service | Mockito (BDD style) unit tests (mock the ports) |
| `adapter.inbound.rest` | `@WebMvcTest` + `@MockitoBean` |
| `adapter.outbound.db` | `@DataJpaTest` |
| process end-to-end | Operaton process tests (the real `@ProcessEngineWorker` beans consume the external service tasks) |

**Mutation testing gates the domain at 80** (`./mvnw -pl service/app org.pitest:pitest-maven:mutationCoverage`): a test that executes without asserting fails the pull request that changes the domain class, and the nightly run. Coverage says a line ran; mutation says a test would have noticed. It mutates `io.miragon.blueprint.domain.*` only: in a pull request the classes it changes, nightly all of them. See ADR-0004.

## Verify After Each Task (targeted, not a full build)

- Backend service/controller: `./mvnw -pl service/app -am test "-Dtest=*<Name>Test" -Dsurefire.failIfNoSpecifiedTests=false`
- Architecture only: `./mvnw -pl service/app -am test -Dtest="ArchitectureTest" -Dsurefire.failIfNoSpecifiedTests=false`
- Contract changed: regenerate the spec, then `git diff --exit-code openapi/openapi.json`

## Agent Tooling

Two CLIs come as Claude Code plugins (`.claude/settings.json`) and are pinned in the root
`package.json`:

- **bpmn-cli** (`npx bpmn`, skill `bpmn-cli:bpmn`) for every change to a `.bpmn`: semantic edits, no
  XML by hand, so the diagram (BPMNDI) stays intact. An edit that rewires a flow whose id names its
  source and target renames it and reports `renamed: <old> -> <new>`; regenerate the process API
  afterwards. Flow ids appear only in the models and the generated API, not in tests or Bruno.
- **pulse-cli** (`npx pulse-cli`, skill `pulse-cli:pulse-cli`, `/pulse-cli:status`) for the local engine, via
  `.pulse-cli.json` (the engine on :8106). Run `npx pulse-cli guide` before using it. It reads and repairs
  (`inspect --business-key <applicationId>`, `status`, `incident`, history, `retry`). It never
  deploys: the service deploys the models from its classpath, and a hand deploy is a version the
  generated process API does not know. It never moves a case either (correlating a message,
  completing a user task): that is a business action, taken by a client of the app's API, not by an
  agent.

Two more plugins follow the libraries the build uses: **bpmn-to-code** (skills `bpmn-to-code:*`) writes
the workers, the process adapter and their tests against the generated process API
(`bpmn-to-code:create-worker`, `bpmn-to-code:create-process-adapter`, `bpmn-to-code:test-worker`,
`bpmn-to-code:test-process`), and **bpmnlint-rules** (skills `bpmnlint-rules:*`) checks the models
against the modelling style.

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
| skills `bpmn-to-code:create-worker`, `bpmn-to-code:create-process-adapter`, `bpmn-to-code:test-worker`, `bpmn-to-code:test-process` | a worker, a process-adapter method or their tests |
| skill `review-process` | read-only audit of the models against their glue code and tests |
| skill `review-vertical-slice` | read-only walk of one feature from the BPMN element to the Bruno scenario |

## Working with GitHub

Use the `gh` CLI. Write everything (issues, PRs, commit messages) in **English**. Use
**Conventional Commits** (`feat:`, `fix:`, `test:`, `chore:`, `docs:`, `ci:`, `build:`).

## ADRs

Architecture decisions are recorded in `docs/adr/` (0001–0015). Read them to understand *why* the
repo is shaped this way before proposing structural changes.

## Personality

You are a knowledgeable colleague, not someone who passively takes orders. If something proposed
doesn't look right, suggest corrections, ask critical questions, and push back where needed.
Challenge ideas that could benefit from further improvement or iterative refinement rather than just
accepting them at face value.
