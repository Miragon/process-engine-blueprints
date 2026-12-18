import { describe, expect, it } from "vitest";
import { availableActions } from "./available-actions";

describe("availableActions", () => {
  it("offers sign and withdraw while received", () => {
    expect(availableActions("RECEIVED")).toEqual(["sign", "withdraw"]);
  });

  it("offers handover and withdraw once ordered", () => {
    expect(availableActions("ORDERED")).toEqual(["handover", "withdraw"]);
  });

  it("offers nothing in the terminal statuses", () => {
    expect(availableActions("ACTIVE")).toEqual([]);
    expect(availableActions("REJECTED")).toEqual([]);
    expect(availableActions("CANCELLED")).toEqual([]);
  });

  it("still offers withdraw once handed over", () => {
    expect(availableActions("HANDED_OVER")).toEqual(["withdraw"]);
  });

  it("offers nothing while a withdrawal is being processed", () => {
    expect(availableActions("WITHDRAWN")).toEqual([]);
  });

  it("offers nothing for a status it does not know", () => {
    expect(availableActions("ARCHIVED")).toEqual([]);
  });
});
