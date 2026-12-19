# AGENTS.md

Guidance for AI agents (and humans) working in this repo. This is the real file; `CLAUDE.md` just
imports it.

## Project Overview

A headless **MiraVelo bike-leasing** example marked **beta**: the flow the sibling blueprints model in
BPMN, written as Temporal workflows in Kotlin, with an enforced hexagonal architecture and a REST API —
no frontend. There is no process model.

- **Backend** — Spring Boot 4, hexagonal, Temporal 1.40 with `@WorkflowImpl` and `@ActivityImpl`. Package
  root `io.miragon.blueprint`.
- **Kotlin only.** `blueprint.yaml` states why there is no Java variant.
- **Core shared with `zeebe-native`.** `domain/`, `application/`, their tests, `V1__init.sql` and
  `openapi/openapi.json` are byte-identical; the monorepo's `drift.yml` enforces it. A change there goes to
  both examples, so keep KDocs engine-neutral.
- **The REST surface** is described by `openapi/openapi.json`: springdoc generates it from the
  controllers, and it is **committed and drift-gated**. See
  [ADR-0003](docs/adr/0003-openapi-as-the-checked-in-contract.md).
- **BPMN to Temporal:** the concept mapping and the deliberate differences are in
  [ADR-0014](docs/adr/0014-temporal-as-a-beta-next-to-the-bpmn-engines.md).

## Repository Map

```
kotlin-gradle/service/
  common-architecture-tests/   reusable architecture rule suite
  common-temporal/             Temporal glue: connection defaults, Kotlin data converter
  common-temporal-test/        helpers for process tests on the test server
  app/                         the bike-leasing service (hexagonal)
    adapter/inbound/rest        domain REST controllers + OpenAPI / CORS / problem-details config
    adapter/inbound/temporal    one *Activity per use case
    adapter/outbound/temporal   starts, signals and updates the workflow + task inbox
    adapter/outbound/db         JPA persistence (leasing applications + bike portfolio)
    adapter/outbound/…          simulated dealer / contract / insurance / notification adapters
    adapter/process             workflows, activity contracts (<Process>Activities.kt), payloads, credit rule
    application/{port,service}  use-case ports and their services
    domain/{leasing,bike}       pure domain model
    resources/db/migration      Flyway versioned schema migrations
```

Around it:

```
bruno/                         REST scenarios (happy-path / abort / not-solvent / …)
openapi/                       the checked-in, drift-gated OpenAPI contract (openapi.json)
docs/                          Architecture Decision Records
stack/                         Temporal dev server + Postgres (docker compose)
.github/                       pre-merge + nightly pipelines + Dependabot
.claude/                       skills (incl. the review skill)
scripts/create-starter.sh      flattens the example into a plain project (runs on export)
```

### Left out on purpose

The BPMN examples carry these; they have nothing to work on here:

| Left out | Why |
|---|---|
| `package.json`, `.bpmnlintrc`, `.claude/hooks/lint-bpmn.sh`, `.githooks/pre-commit` | bpmnlint and bpmn-cli need a model |
| `designiq.yml` | designIQ opens process models |
| skill `review-process`, bpmn plugins in `.claude/settings.json` | they audit models against their glue |
| bpmn-to-code | it generates the process API from a model |
| `bruno/06-incident-demo` | no incidents in Temporal |

## Development Setup

Two commands to a running stack — Temporal and Postgres, then the backend on :8108, which connects to
Temporal on :7241:

```bash
docker compose -f stack/docker-compose.yml up -d
```

```bash
cd kotlin-gradle && ./gradlew :service:app:bootRun
```

### Ports (one source of truth — keep README and this file in sync)

| What | Port |
|---|---|
| Postgres (app read-model DB) | 5448 |
| Backend REST | 8108 |
| Temporal gRPC | 7241 |
| Temporal UI | 8241 |
| OpenAPI spec · Swagger UI | 8108/v3/api-docs · 8108/swagger-ui.html |
| Actuator (health/liveness/readiness · prometheus) | 8108/actuator |

## Build Commands

| Area (run in `kotlin-gradle/`) | Command |
|---|---|
| Backend (arch + unit + process + spec export) | `./gradlew build` |
| Mutation testing (gate 80) | `./gradlew :service:app:pitest` |
| Regenerate the OpenAPI contract | `./gradlew :service:app:test --tests "io.miragon.blueprint.adapter.inbound.rest.OpenApiSpecExportTest"` |
| Backend OCI image | `./gradlew :service:app:bootBuildImage` |

| Area (repo root) | Command |
|---|---|
| Verify the OpenAPI contract after regenerating it | `git diff --exit-code openapi/openapi.json` |
| API scenarios (running stack) | `cd bruno && npx --yes @usebruno/cli@4.0.0 run . --env local -r --exclude-tags=demo-data` |

The OCI image decision is [ADR-0011](docs/adr/0011-build-and-deployment-approach.md); the how-to is
CONTRIBUTING "Run it in containers".

## Architecture — the rules are machine-enforced

The backend's hexagonal rules live in `service/common-architecture-tests` (ArchUnit, plus a
source-level tool for the rules bytecode cannot express) and **fail the build**. Read
`HexagonalArchitectureTest` and `NamingConventionArchitectureTest` before writing code. The hard rules:

- **One inbound port per controller or activity.** `onlyFulfilOneUseCase` counts constructor params in
  `application.port.inbound` and fails at >1.
- **`adapter/process` stays deterministic.** It may depend on Temporal, Kotlin, Java and itself only.
  Time, randomness, I/O and Spring beans belong in an activity.
- **No new top-level `config` package.** The root package holds only the
  `@SpringBootApplication` class, and `io.miragon.blueprint.config` would fail the containment rule.
  Cross-cutting `@Configuration` (CORS, OpenAPI, error handling) goes in `adapter.inbound.rest`, the
  configuration of a technology client in its `adapter.outbound.<technology>` — the `Configuration`
  suffix is whitelisted in both. Engine wiring belongs in `common-temporal`.
- **The workflow owns the order of steps.** An activity calls one use case and decides nothing.
- **Suffixes:** inbound port `UseCase|Query`; outbound `Port|Repository|Process`; service
  `Service|Configuration`; `adapter.inbound.rest` `Controller|Dto|Input|Mapper|Configuration`;
  `adapter.inbound.temporal` `Activity`; `adapter.outbound` `PersistenceAdapter|Adapter|Mapper|Entity|Repository|Configuration|Publisher`.
- **Spring Data types stop at the adapter.** Ports own their own `Filter`/`Page`/`Criteria` types.
- **Engine types stay in the engine adapters.** `ArchitectureTest.EngineBoundary` names the engine's
  packages and the adapters allowed to use them. An engine exception the rest of the service must react
  to is translated in the adapter, for example into `NoSuchElementException` (→ 409).

**Complexity and size limits** fail the build too: cyclomatic complexity 10, 40 lines per method (60 in a
test), limits on nesting and at most 7 parameters. They live in `kotlin-gradle/config/detekt/detekt.yml`
(detekt, every Kotlin module). When one fires, split the method. Never raise a limit, suppress a finding or
weaken a rule to get the build green: that is the user's decision, and Claude Code asks before it edits these
files or the architecture tests (see
[ADR-0015](docs/adr/0015-complexity-and-size-limits-as-a-regression-guard.md)).

Every rule proves that it fires (repository ADR-0005): `service/common-architecture-tests/src/test` breaks each
architecture rule with a fixture class and runs detekt with the real configuration over `config/<tool>/fixtures`. A
new or changed rule changes its fixture and proof in the same pull request. A failing proof means a rule stopped
firing, not that the fixture is wrong.

## Changing a workflow

A running case replays its history against the current code. Reordering, adding or removing an activity
or timer breaks replay of running cases unless it is guarded with `Workflow.getVersion`. The dev server
keeps nothing across a restart, so this only bites on a real cluster.

## Testing

TDD. Match the test style to the layer:

| Layer | Test style |
|---|---|
| domain | plain unit tests |
| application service | unit tests with mocked ports |
| `adapter.inbound.rest` | `@WebMvcTest` with the use case mocked |
| `adapter.inbound.temporal` | plain unit tests with the use case mocked |
| `adapter.outbound.db` | Spring Data JPA slice tests |
| process end-to-end | `BikeLeasingProcessTest` on the in-memory test server: real activities and process adapter, use cases mocked, one test per branch |

**Mutation testing gates the domain at 80**: a test that executes without asserting fails the pull request that changes the domain class, and the nightly run. It mutates `io.miragon.blueprint.domain.*` only: in a pull request the classes it changes, nightly all of them.
See ADR-0004.

## Verify After Each Task (targeted, not a full build)

In `kotlin-gradle/`:

- Backend service/controller: `./gradlew :service:app:test --tests "*<Name>Test"`
- Architecture only: `./gradlew :service:app:test --tests "io.miragon.blueprint.ArchitectureTest*"`
- Workflow changed: `./gradlew :service:app:test --tests "io.miragon.blueprint.adapter.process.*"`

From the repo root:

- Contract changed: regenerate the spec, then `git diff --exit-code openapi/openapi.json`

## Agent Tooling

Diagnose a running case in the Temporal UI (<http://localhost:8241>): the workflow id is the application
id, the child workflow is `<applicationId>-cancel-order`. Moving a case on (signalling a workflow) is a
business action, taken by a client of the app's API or by a human, not by an agent.

Skills live in `.claude/skills/` in the open Agent Skills format (see
[.claude/README.md](.claude/README.md)); any agent can follow them:

| Use | When |
|---|---|
| skill `implement-issue` | take a GitHub issue from plan (with approval) to a verified change |
| skill `review-change` | review a diff or PR, findings by severity |
| skill `create-adr` | record a decision in `docs/adr/` |
| skills `create-rest-controller`, `create-persistence-adapter` | one building block of a layer, with its production and test pattern |
| skill `review-vertical-slice` | read-only walk of one feature from the workflow step to the Bruno scenario |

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
