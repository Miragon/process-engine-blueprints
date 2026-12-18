import { describe, expect, it } from "vitest";
import { formatDateTime, formatEuro } from "./format";

describe("formatDateTime", () => {
  it("formats a timestamp in German", () => {
    expect(formatDateTime("2026-08-17T09:30:00")).toBe("17.08.2026, 09:30");
  });

  it("is empty for a missing or unreadable timestamp", () => {
    expect(formatDateTime(null)).toBe("");
    expect(formatDateTime(undefined)).toBe("");
    expect(formatDateTime("")).toBe("");
    expect(formatDateTime("not a date")).toBe("");
  });
});

describe("formatEuro", () => {
  it("formats an amount in whole euros, with a non-breaking space before the sign", () => {
    expect(formatEuro(3500)).toBe("3.500\u00a0€");
    expect(formatEuro(0)).toBe("0\u00a0€");
  });

  it("is empty for a missing amount", () => {
    expect(formatEuro(null)).toBe("");
    expect(formatEuro(undefined)).toBe("");
  });
});
