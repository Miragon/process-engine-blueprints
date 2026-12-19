import { globSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

/**
 * Guardrail guard: no inline lint suppressions. Oxlint honours disable comments and has no switch to ignore them,
 * so this test fails on any such comment. An exception goes into `.oxlintrc.json`, where it is reviewed (docs/adr/0005-oxlint-as-the-only-linter.md).
 * The TypeScript directives are covered by Oxlint's `ban-ts-comment`.
 */
const PROJECT_ROOT = join(__dirname, "..", "..", "..");
const SOURCES = ["src/**/*.{ts,tsx}", "e2e/**/*.ts"];
const GENERATED = ["src/shared/api/generated/**", "src/app/route-tree.gen.ts"];
const SUPPRESSION = new RegExp(["(es|ox)lint", "-(disable|enable)"].join(""));
const FIXTURE_ROOT = join(PROJECT_ROOT, "guardrails", "fixtures", "guards", "suppression");

function suppressedFiles(root: string): string[] {
  const files = globSync(SOURCES, { cwd: root, exclude: GENERATED });
  return files.filter((file) => SUPPRESSION.test(readFileSync(join(root, file), "utf8")));
}

describe("lint suppression guard", () => {
  it("finds no inline lint suppression in the sources", () => {
    expect(globSync(SOURCES, { cwd: PROJECT_ROOT, exclude: GENERATED }).length).toBeGreaterThan(0);
    const violations = suppressedFiles(PROJECT_ROOT);
    expect(violations, violations.join("\n")).toEqual([]);
  });

  it("fires on its fixture (repository ADR-0005)", () => {
    expect(suppressedFiles(FIXTURE_ROOT)).toEqual(["src/disable-comment.ts"]);
  });
});
