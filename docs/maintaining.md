# Maintaining the repository

## Generated files

`npm run generate` writes, and CI checks with `npm run generate:check`:

| File | Generated from |
|---|---|
| `.github/workflows/<example>.<file>.yml` | `examples/<example>/.github/workflows/{pre-merge,nightly}*.yml` |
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
  and `fullstack-cibseven-embedded` on their first variant, plus every example it touches directly.
- The pre-merge workflow of a selected variant runs without its `backend` job: the starter build covers it.
  Mutation testing does not run on pull requests at all.
- `_blueprint.yml` per selected example: every starter exported to a folder outside the checkout, linted, built and compared with the committed OpenAPI contract and process API.
- Nightly: the nightly checks (mutation testing of the domain, Bruno, cross-browser e2e for fullstack) and
  `_blueprint.yml` of the examples changed in the last 25 hours, every example if a change outside `examples/`
  landed; on Sundays and on demand all of them. Nightly failures only reach GitHub's default notifications.

## Dependabot

One entry per example, build tool and ecosystem; groups and multi-ecosystem groups are prefixed with the example
and pull requests are labelled `example:<name>`, so an update of one example never waits for another. GitHub
Actions are bumped once for the root and all examples. Patch and minor updates are auto-merged once `CI gate` is
green (`dependabot-automerge.yml`), majors only when they touch nothing but workflow files, after a seven-day
cooldown; a red Dependabot pull request is handed to `dependency-repair.yml` (needs the
`claude-maintenance` environment and `CLAUDE_CODE_OAUTH_TOKEN`).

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
identical again fails until it is removed, so the list cannot go stale. The reason is free text: why the file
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
3. Re-create what does not move: the `claude-maintenance` environment and its secret, and the rulesets.

## Knowledge base

`docs/` is also a VitePress site, built with the Miragon docs kit (`@miragon/docs-starter`) as its own npm
project: `docs/package.json` and `docs/package-lock.json`, apart from the maintainer tooling in the root.

| What | Where |
|---|---|
| Pages | Markdown in `docs/`. `docs/README.md` is the index on GitHub and the start page of the site |
| Navigation and sidebar | `docs/.vitepress/config.ts`. The owner comes from the root `package.json` |
| Links to files outside `docs/` | written as relative paths, so they work on GitHub; the site turns them into links to GitHub (`docs/.vitepress/repository-links.ts`) |
| Self-check | `<SelfCheck correct="B">` around a question, a list of options and a `<details>` with the answer (`docs/.vitepress/theme/SelfCheck.vue`). GitHub and a browser without JavaScript show that Markdown as it is |
| Pictures of two variants | one small SVG per variant in `docs/images/`, on a white card so it reads in light and dark, with the engine in blue and a green bar for the reach of a transaction, placed next to each other in a two-column table. Mermaid is for single, wide diagrams (`flowchart LR`) |
| Diagram of the simplified process | `docs/images/leasing-simplified.bpmn`, rendered to the PNG next to it with `bpmn render` |
| Build and smoke test | `cd docs && npm ci && npm run build && npm test` |
| Publishing | `.github/workflows/docs.yml` builds on every pull request that touches `docs/` and deploys to GitHub Pages from `main`. The Pages source of the repository must be set to "GitHub Actions" |

A claim about a product gets a tag and an entry in [`sources.md`](sources.md) with the research date; an
assessment is marked as an opinion. The matrix in [`choose.md`](choose.md) is written by hand from
`examples/*/blueprint.yaml`: update it when an example is added or its status changes.
