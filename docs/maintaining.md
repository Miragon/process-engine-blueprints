# Maintaining the repository

## Generated files

`npm run generate` writes, and CI checks with `npm run generate:check`:

| File | Generated from |
|---|---|
| `.github/workflows/<example>.<file>.yml` | `examples/<example>/.github/workflows/{pre-merge,nightly}*.yml` and the workflows they call locally (`mutation*.yml`) |
| `.github/workflows/ci.yml`, `nightly.yml` | the examples and their workflows |
| `.github/dependabot.yml` | `examples/*/.github/dependabot.yml` |
| `tooling/create-blueprint/catalog.json` | `examples/*/blueprint.yaml` and the root `package.json` |
| `README.md` (badges, quick start, examples table) | `examples/*/blueprint.yaml` and the root `package.json` |
| `.idea/misc.xml`, `.idea/gradle.xml` | the `variants` of `examples/*/blueprint.yaml` |

The example's own files stay what a starter gets; the root copies only make them run in the monorepo.

The two `.idea` files let IntelliJ import every variant when the repository root is opened: each Maven or Gradle build is linked on its own and keeps its own wrapper, nothing is shared at build time.

## Branch rules

One ruleset, `main`, protects the default branch:

| Rule | Why |
|---|---|
| Pull request required, squash merge only, open review threads resolved | every change is reviewed as one unit and lands as one commit with the PR title and body |
| `CI gate` must pass (from GitHub Actions) | the one check that is always reported; the example jobs it waits for are skipped when a PR does not touch them, so they cannot be required themselves |
| Linear history, signed commits | `main` reads as a list of signed, squashed changes |
| No force push, no deletion | the history the examples were imported with stays |

The branch does not need to be up to date before merging: that would re-run the CI of every example on each update.
Repository admins may bypass the rules **on a pull request only**, never with a direct push. That is the way in for
importing another repository with its history (skill `add-example`): a merge commit of unrelated histories cannot be
squashed or signed.

## CI

- `CI gate` is the only required status check. It fails when any job it needs failed or was cancelled, and passes
  when examples were skipped because the pull request did not touch them.
- `scripts/changed-examples.mjs` selects examples and variants. A path of a variant selects that variant, any other
  path of an example its first variant, and a Markdown-only change no variant.
- A change outside `examples/` (except `README.md`, `docs/`, `.claude/`) checks `operaton-remote`, `zeebe-native`
  and `frontend-react` on their first variant, plus every example it touches directly.
- The pre-merge workflow of a selected variant runs without its `backend` job: the starter build covers it.
  Its `mutation` job runs PIT only on the domain classes the pull request adds or changes (gate 80, ADR-0004 of
  each example) and is skipped when it changes none.
- `Dependency review` fails a pull request that adds a dependency with a known vulnerability (runtime scope, any
  severity). It sees what GitHub's dependency graph sees: `pom.xml`, `package-lock.json` and the Actions in
  workflows, not Gradle builds.
- `_blueprint.yml` per selected example: every starter exported to a folder outside the checkout, linted, built and compared with the committed OpenAPI contract and process API. The starter with the frontend is checked once per example, not per variant. The variants and whether an example has a frontend come from `blueprint.yaml` through `npm run generate`.
- Nightly: the nightly checks (mutation testing of the domain, Bruno, e2e of the frontend against one example per engine family) and
  `_blueprint.yml` of the examples changed in the last 25 hours, every example if a change outside `examples/`
  landed; on Sundays and on demand all of them. Its last job, `Nightly report` (`scripts/nightly-report.mjs`), writes the
  run's summary: the failed jobs with a link to their log, then one row per example and one column per kind of check.
  Gradle writes its own job summary only for a failed build, so the report is not buried. Nightly failures only reach
  GitHub's default notifications.
- Gradle cache: `setup-gradle` keys its cache by job id, which is the same in every example, so the generator gives
  each example its own. The starter build (`starter-<example>`) and the mutation tests (`pit-<example>`) save one;
  Bruno only reads the starter's, which it needs from an earlier nightly. The caches leave out Gradle's `transforms`,
  which it derives locally. Together with the Maven caches they stay under GitHub's 10 GB, an entry per job would not.
- Maven cache: one per example, keyed on its `pom.xml` files and Maven wrapper, with the dependencies and the Maven
  distribution. Only the starter build on `main` saves it; Bruno and the mutation tests read it. After a dependency
  update an example's Maven jobs download everything until the next nightly has saved the new cache.

## REST contract

Every example exposes the same REST API, so one frontend works with any of them. `npm run contract` (in CI) fails
unless the `openapi/openapi.json` of all examples is equal after sorting keys and ignoring `info.description` and
empty response `content`. The committed copy in
`examples/frontend-react/openapi/` counts as one of them. After a change to a controller, regenerate the contract in
every example (skill `fan-out-change`) and take it over in the frontend (its skill `sync-api-client`).

## The frontend module

`examples/frontend-react` has `kind: frontend` in its `blueprint.yaml` and no variants. The generator gives it a
pre-merge job (selected by its folder, no variant) and its Dependabot entries, but no starter build, no row in the
README table and no entry in the starter catalog. Drift does not compare it with the examples.

## Dependabot

One entry per example, build tool and ecosystem; groups and multi-ecosystem groups are prefixed with the example
and pull requests are labelled `example:<name>`, so an update of one example never waits for another. GitHub
Actions are bumped once for the root and all examples. Patch and minor updates are auto-merged once `CI gate` is
green (`dependabot-automerge.yml`), majors only when they touch nothing but workflow files; a red Dependabot pull
request waits for a human. A GitHub Action is bumped only seven days after its release (`cooldown.default-days`):
Dependabot has no per-semver cooldown for GitHub Actions, so the wait covers every Actions update, not just majors.

## Host ports

Every example binds its own host ports, so the stacks and apps of any two examples run side by side without
overrides. Each stack has its own compose project name (`name:` in `stack/docker-compose.yml`), and the example's
number `n` picks the ports (1 `cibseven-embedded`, 2 `cibseven-process-engine-api`, 3 `cibseven-remote`,
4 `fluxnova-embedded`, 5 `operaton-embedded`, 6 `operaton-process-engine-api`, 7 `operaton-remote`, 8 `temporal-native`,
9 `zeebe-native`, 10 `zeebe-process-engine-api`, 11 `zeebe-vanillabp`):

| What | Port |
|---|---|
| App (REST; the worker in the remote examples) | `8100 + n` |
| Engine host (remote examples), Camunda 8 web apps and REST API | `8200 + n` |
| Postgres | `5440 + n` |
| Zeebe gRPC · management · Elasticsearch HTTP · transport | `26500 + n` · `9600 + n` · `9200 + n` · `9300 + n` |
| Temporal gRPC · UI | `7240 + n` · `8240 + n` |
| EnterpriseGlue (`operaton-embedded`) | `8300 + n` |

`npm run drift` fails when two examples bind the same host port (a `ports:` mapping in a compose file or a
`server.port` in an `application.yaml`), or when `appPort` in `blueprint.yaml` is not the port of any of the example's
services. A new example takes the next free number.

A stack that was started before the ports changed runs under the old compose project `stack` (and the container names
`bikeleasing-postgres`, `bikeleasing-zeebe`, `elasticsearch`): stop it once with `docker compose -p stack down`.

## Drift between examples

Every file of every example must be accounted for. `npm run drift` (in CI and in the pre-commit hook) fails
unless each file is

- identical to its copies in other examples of the same language (`kotlin-gradle/` with `kotlin-gradle/`,
  `java-maven/` with `java-maven/`; a single-variant example at the root has its `service/` compared as
  `<variant>/service/`), after replacing the engine names listed under `engines` in
  `drift.yml`; the generated `drift.lock.yml` records which examples share which file, so a copy that drifts
  fails, or
- listed in `drift.yml` with a reason: `differs` (compared, allowed to differ) or `independent` (never compared,
  Dependabot bumps it per example: build files, wrappers, lockfiles, stacks, workflows).

A file that becomes identical to another copy fails until it is locked, and a `differs` entry whose files are all
identical again fails until it is removed, so the list cannot go stale. A file whose copies split into several
locked groups (say one per engine family) fails unless it is listed under `differs`: each group being identical
inside does not make the split intended. The reason is free text: why the file
differs and whether it is still to be aligned. Prefer exact paths over globs in `differs`, so a new file has to
be decided on.

Both variants of an example are checked by the same command: the same source and test files in `kotlin-gradle/`
and `java-maven/` (path without `src/<lang>/` and extension), the same test methods in each test class (by
`@DisplayName` or method name, ignoring case and punctuation), and identical `identicalResources` from
`blueprint.yaml`. `languageOnly` lists the exceptions, each with a reason.

After an intended change run `npm run drift:update` and commit `drift.lock.yml` with it.

`temporal-native` is the example without BPMN. It shares the core of `zeebe-native` through its own rule, so a
change to `domain/`, `application/`, the migration or the contract of `zeebe-native` goes there too, and that core
stays free of engine names. It has no `package.json`, so `_blueprint.yml` skips Node and bpmnlint for it.

## Starters

Nothing is published or released. `npx --allow-git=root github:<owner>/process-engine-blueprints` installs the root package from
GitHub (only `tooling/create-blueprint`, per `files` in `package.json`), and its CLI clones the repository at
`--ref` (default `main`) and runs `tooling/starter/export.sh`. A merged change is what the next user gets, so
`_blueprint.yml` builds every starter of a selected example on each pull request. Trainings that need a fixed state
point `--ref` at a tag.

## Moving the repository

The owner appears only in the root `package.json` (`scripts/check-owner.sh` enforces it). To move:

1. Transfer the repository on GitHub (old URLs redirect).
2. Change `repository.url` in `package.json`, run `npm run generate`, commit.
3. Re-create what does not move: the rulesets.
