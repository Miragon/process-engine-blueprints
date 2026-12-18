import { globSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

/**
 * Guardrail guard: no inline lint suppressions. Oxlint honours disable comments and has no switch to ignore them,
 * so this test fails on any such comment. An exception goes into `.oxlintrc.json`, where it is reviewed (ADR-0005).
 * The TypeScript directives are covered by Oxlint's `ban-ts-comment`.
 */
const PROJECT_ROOT = join(__dirname, "..", "..", "..");
const SOURCES = ["src/**/*.{ts,tsx}", "e2e/**/*.ts"];
const GENERATED = ["src/shared/api/generated/**", "src/app/route-tree.gen.ts"];
const SUPPRESSION = new RegExp(["(es|ox)lint", "-(disable|enable)"].join(""));

describe("lint suppression guard", () => {
  it("finds no inline lint suppression in the sources", () => {
    const files = globSync(SOURCES, { cwd: PROJECT_ROOT, exclude: GENERATED });
    expect(files.length).toBeGreaterThan(0);

    const violations = files.filter((file) =>
      SUPPRESSION.test(readFileSync(join(PROJECT_ROOT, file), "utf8")),
    );

    expect(violations, violations.join("\n")).toEqual([]);
  });
});
