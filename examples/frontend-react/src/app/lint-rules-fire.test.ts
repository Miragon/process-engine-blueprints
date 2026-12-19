import { spawnSync } from "node:child_process";
import { cpSync, mkdtempSync, rmSync, symlinkSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";

/**
 * Harness quality guard (repository ADR-0005): every lint rule we configured still fires. Each fixture under
 * `guardrails/fixtures/lint/src` plants one violation, at a path that mirrors `src` so the path-based rules apply.
 * The fixtures are linted with the real `.oxlintrc.json` in a temporary copy, and each must report exactly its
 * rule. The `-allowed` fixtures prove an exception and must stay clean.
 */
const PROJECT_ROOT = join(__dirname, "..", "..");
const FIXTURES = join(PROJECT_ROOT, "guardrails", "fixtures", "lint");
const OXLINT = join(PROJECT_ROOT, "node_modules", ".bin", "oxlint");

interface Diagnostic {
  code: string;
  filename: string;
  help?: string;
}

const EXPECTED_RULE_BY_FIXTURE: Record<string, string> = {
  "src/widgets/fixture/model/processes-import.ts": "eslint(no-restricted-imports)",
  "src/widgets/fixture/model/deep-import.ts": "eslint(no-restricted-imports)",
  "src/widgets/fixture/model/generated-import.ts": "eslint(no-restricted-imports)",
  "src/widgets/fixture/model/complexity.ts": "eslint(complexity)",
  "src/widgets/fixture/model/max-depth.ts": "eslint(max-depth)",
  "src/widgets/fixture/model/max-params.ts": "eslint(max-params)",
  "src/widgets/fixture/model/max-lines-per-function.ts": "eslint(max-lines-per-function)",
  "src/widgets/fixture/model/cycle-first.ts": "import(no-cycle)",
  "src/widgets/fixture/model/cycle-second.ts": "import(no-cycle)",
  "src/widgets/fixture/model/ban-ts-comment.ts": "typescript(ban-ts-comment)",
  "src/widgets/fixture/model/no-floating-promises.ts": "typescript(no-floating-promises)",
  "src/widgets/fixture/model/expect-expect.test.ts": "vitest(expect-expect)",
  "src/widgets/fixture/ui/no-multi-comp.tsx": "react(no-multi-comp)",
  "src/widgets/fixture/ui/jsx-no-literals.tsx": "react(jsx-no-literals)",
  "src/widgets/fixture/ui/jsx-no-literals-attribute.tsx": "react(jsx-no-literals)",
  "src/widgets/fixture/ui/exhaustive-deps.tsx": "react-hooks(exhaustive-deps)",
};

const IMPORT_RULE_HINT_BY_FIXTURE: Record<string, string> = {
  "src/widgets/fixture/model/processes-import.ts": "the FSD `processes` layer is banned",
  "src/widgets/fixture/model/deep-import.ts": "import slices through their public index.ts",
  "src/widgets/fixture/model/generated-import.ts": "only entities/*/api and features/*/api",
};

let diagnostics: Diagnostic[] = [];
let workDir = "";

function lintFixtures(): Diagnostic[] {
  workDir = mkdtempSync(join(tmpdir(), "guardrail-fixtures-"));
  cpSync(FIXTURES, workDir, { recursive: true });
  cpSync(join(PROJECT_ROOT, ".oxlintrc.json"), join(workDir, ".oxlintrc.json"));
  cpSync(join(PROJECT_ROOT, "tsconfig.json"), join(workDir, "tsconfig.json"));
  symlinkSync(join(PROJECT_ROOT, "node_modules"), join(workDir, "node_modules"), "dir");
  const run = spawnSync(OXLINT, ["-c", ".oxlintrc.json", "--format", "json", "src"], {
    cwd: workDir,
    encoding: "utf8",
  });
  return (JSON.parse(run.stdout) as { diagnostics: Diagnostic[] }).diagnostics;
}

function rulesIn(fixture: string): string[] {
  return [...new Set(diagnostics.filter((d) => d.filename === fixture).map((d) => d.code))].sort();
}

describe("lint rules fire on their fixtures", () => {
  beforeAll(() => {
    diagnostics = lintFixtures();
  });
  afterAll(() => rmSync(workDir, { recursive: true, force: true }));

  it.each(Object.entries(EXPECTED_RULE_BY_FIXTURE))("%s reports %s", (fixture, rule) => {
    expect(rulesIn(fixture)).toEqual([rule]);
  });

  it.each(Object.entries(IMPORT_RULE_HINT_BY_FIXTURE))("%s names its pattern", (fixture, hint) => {
    expect(diagnostics.find((d) => d.filename === fixture)?.help).toContain(hint);
  });

  it("reports nothing else, so the allowed fixtures stay clean", () => {
    const reported = [...new Set(diagnostics.map((d) => d.filename))].sort();
    expect(reported).toEqual(Object.keys(EXPECTED_RULE_BY_FIXTURE).sort());
  });
});
