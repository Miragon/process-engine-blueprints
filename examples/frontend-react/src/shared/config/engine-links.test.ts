import { describe, expect, it } from "vitest";
import { parseEngineLinks } from "./engine-links";

describe("parseEngineLinks", () => {
  it("returns no links when nothing is configured", () => {
    expect(parseEngineLinks(undefined)).toEqual([]);
    expect(parseEngineLinks("")).toEqual([]);
  });

  it("reads the configured links in order", () => {
    const raw = JSON.stringify([
      { label: "cockpit", href: "http://localhost:8101/camunda/app/cockpit/" },
      { label: "tasklist", href: "http://localhost:8101/camunda/app/tasklist/" },
    ]);

    expect(parseEngineLinks(raw).map((link) => link.label)).toEqual(["cockpit", "tasklist"]);
  });

  it("rejects a value that is not a list of labelled links", () => {
    expect(() => parseEngineLinks("not json")).toThrow(/VITE_ENGINE_LINKS/);
    expect(() => parseEngineLinks('[{"label":"cockpit"}]')).toThrow(/VITE_ENGINE_LINKS/);
    expect(() => parseEngineLinks('[{"label":"x","href":"javascript:alert(1)"}]')).toThrow(
      /VITE_ENGINE_LINKS/,
    );
  });
});
