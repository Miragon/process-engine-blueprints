import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

/**
 * Design-system guard: GREEN IS ACCENT-ONLY. `text-gruen` (and the generic
 * `text-accent`) fail WCAG AA as text colors and must never appear as a text
 * utility in any .tsx source file. This test greps the entire src tree and
 * fails if either forbidden substring is found.
 */
const SRC_DIR = join(__dirname, "..", "..");
const FIXTURE_DIR = join(SRC_DIR, "..", "guardrails", "fixtures", "guards", "colour");
const FORBIDDEN = ["text-gruen", "text-accent"];

function collectTsxFiles(dir: string): string[] {
  const results: string[] = [];
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    if (entry.name === "node_modules" || entry.name.startsWith(".")) continue;
    const fullPath = join(dir, entry.name);
    if (entry.isDirectory()) {
      results.push(...collectTsxFiles(fullPath));
    } else if (entry.isFile() && entry.name.endsWith(".tsx")) {
      results.push(fullPath);
    }
  }
  return results;
}

function greenTextIn(dir: string): string[] {
  return collectTsxFiles(dir).flatMap((file) => {
    const content = readFileSync(file, "utf8");
    return FORBIDDEN.filter((token) => content.includes(token)).map(
      (token) => `${file} contains forbidden token "${token}"`,
    );
  });
}

describe("design-system CI guard", () => {
  it("never uses green as a text color in any .tsx file", () => {
    expect(collectTsxFiles(SRC_DIR).length).toBeGreaterThan(0);
    const violations = greenTextIn(SRC_DIR);
    expect(violations, violations.join("\n")).toEqual([]);
  });

  it("fires on its fixture (repository ADR-0005)", () => {
    expect(greenTextIn(FIXTURE_DIR)).toHaveLength(1);
  });
});
