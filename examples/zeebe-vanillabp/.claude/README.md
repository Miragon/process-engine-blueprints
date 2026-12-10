# `.claude/`

Agent tooling for this repo. The guidance itself is in [`AGENTS.md`](../AGENTS.md), which `CLAUDE.md`
imports. The skills use the open Agent Skills format (`SKILL.md`), so any agent can follow them;
`settings.json` and `hooks/` are Claude Code only.

## Skills — `.claude/skills/<name>/SKILL.md`

Workflows, loaded when a task matches their description.

| Skill | When |
|---|---|
| `implement-issue` | take a GitHub issue to a verified change, with a plan approval stop |
| `review-change` | review a PR or diff, findings by severity with a failure scenario |
| `create-adr` | record a decision in `docs/adr/` |
| `create-rest-controller` | one endpoint with its `@WebMvcTest`, carried through `openapi.json` to Bruno |
| `create-persistence-adapter` | entity or workflow aggregate, repository, adapter, migration and `@DataJpaTest` |

The layer skills (`create-*`) are small recipes next to the workflows: each points at the existing
classes as the production pattern and states the test pattern, so the agent writes the test first and
matches the code. `implement-issue` calls them. The process glue comes from the plugins: model edits
with `bpmn-cli:bpmn`, workflow tasks and the process adapter with `bpmn-to-code:create-worker`,
`bpmn-to-code:create-process-adapter`, `bpmn-to-code:test-worker` and `bpmn-to-code:test-process`.
Those skills know job workers, not VanillaBP: take the generated names and the test shape from them,
and the code shape from the existing `@WorkflowTask` classes and `LeasingProcessAdapter`.

## Review skills

Read-only reviewers: they report and change nothing. Claude Code runs them in a forked context
(`context: fork`), so their reading stays out of the main conversation; other agents follow them inline.

| Skill | Does |
|---|---|
| `review-process` | checks the models against their workflow tasks, workflow aggregate, process adapter, tests and modelling conventions |
| `review-vertical-slice` | walks one feature end to end (BPMN → ports → service → controller or workflow task → process test → `openapi.json` → Bruno) |

## Settings and hooks

- `settings.json` denies edits to the generated files (the process API in `adapter/process` and
  `openapi/openapi.json`); the hand-written `LeasingApplicationAggregate` next to the process API stays
  editable. The patterns name no variant directory, so they hold in both variants and
  in every starter. It allows the build commands and read-only `gh` commands, and wires one hook.
  Personal additions go in `settings.local.json` (git-ignored).
- `hooks/lint-bpmn.sh` (PostToolUse) runs `npm run lint:bpmn` after every edit of an executable `.bpmn` and
  hands the findings back to Claude. It changes nothing; the lint itself is defined once in
  `package.json`, which the pre-commit hook and CI run as well.
- `settings.json` also enables three pinned plugins from marketplaces fixed to a release tag:
  `bpmn-cli@miragon-bpmn` (skill `bpmn-cli:bpmn`), `bpmn-to-code@bpmn-to-code` (skills
  `bpmn-to-code:*`) and `bpmnlint-rules@miragon-bpmnlint` (skills `bpmnlint-rules:*`). Claude Code
  installs them once you trust the folder; cloud sessions do not load them. Its `env` sets
  `BPMN_KEEP_FLOW_IDS=1`, so bpmn-cli keeps flow ids stable.

## What goes where

| Kind | Place | Example |
|---|---|---|
| orientation, boundaries, conventions | `AGENTS.md` | "Spring Data types stop at the adapter" |
| a repeatable workflow | a skill | implementing an issue |
| an independent read-only review | a skill with `context: fork` | model ↔ glue consistency |
| a rule a machine can check | a test, linter or CI step | ArchUnit, bpmnlint, drift checks |
| feedback right after an edit | a hook (small, no side effects) | bpmnlint on `.bpmn` |
| a hard no on a path | a deny rule in `settings.json` | editing generated files |

One fact, one place: a skill links to `AGENTS.md` instead of repeating it. Keep skill descriptions
quoted (an unquoted ` #` starts a YAML comment and cuts them off). A `variant:` marker must stand on a
line of its own, or `scripts/create-starter.sh` leaves it behind. `.claude/logs/` is local and
git-ignored.
