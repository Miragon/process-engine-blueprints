---
name: add-example
description: Add a new example to this monorepo, or import an existing standalone repository as one, so that CI, Dependabot, the README table and the starter CLI pick it up. Use when the user wants to add, import or migrate an example or blueprint into examples/.
---

# Add an example

1. **Name it** `<engine>-<integration>` (engine: `cibseven`, `operaton`, `fluxnova`, `zeebe`, `temporal`; integration:
   `embedded`, `remote`, `process-engine-api`, `native`, `vanillabp`, or a new one the user names).
2. **Bring the files.**
   - Importing a repository keeps its history:
     `git filter-repo --to-subdirectory-filter examples/<name>` on a fresh clone, then
     `git merge --allow-unrelated-histories` into the branch. The `main` ruleset allows only signed squash
     merges, so such a PR is merged by a repository admin with *Merge commit* and the bypass on the pull request;
     squashing would drop the history.
   - A new example starts as a copy of the closest existing one.
3. **Shape it like the others:** variants in `kotlin-gradle/` and `java-maven/`, its own
   `.github/workflows/pre-merge*.yml` and `nightly*.yml`, `.github/dependabot.yml`, `package.json` with
   `lint:bpmn`, `stack/`, `bruno/`, `openapi/`, and `scripts/create-starter.sh` when it has two variants. An
   example without BPMN models leaves out `package.json` and the bpmnlint tooling: `_blueprint.yml` skips
   Node and the lint step when there is no `package-lock.json`.
4. **Describe it** in `examples/<name>/blueprint.yaml` (copy one): `engine`, `integration`, `topology`
   (`embedded` or `remote`), `summary`, `stack`, `variants` with their paths, `identicalResources`, and
   `missingVariants` with a reason when it has only one. New engine or integration values also need a label in
   `scripts/lib/readme.mjs`. `appPort` (the backend's port), `engineApi` (the engine's REST API, for the e2e timer helpers) and
   `engineUis` (label and URL of the engine's own UIs) tell the starter with the frontend how to configure it; an
   example without `appPort` offers no frontend. Give the example its own host ports (the next free number, see
   docs/maintaining.md "Host ports") and a `name:` in its compose file; `npm run drift` fails on a clash. `containers` lists the backend images (`module` and `image`, as
   configured in the build files, plus `env` where the dev defaults do not reach the stack from the host network).
5. **Regenerate and check:** `npm run generate`, `npm run drift:update`, then `npm run drift`: every file
   the new example does not share with another one must get a reason in `drift.yml` (`differs`), and sources
   in one variant only go to `languageOnly`;
   `npm test`, and `tooling/starter/export.sh <name> <variant> /tmp/<name>` plus its build.
