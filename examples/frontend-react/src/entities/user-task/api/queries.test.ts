import { describe, expect, it } from "vitest";
import { pendingClarificationKeys } from "./queries";

describe("pendingClarificationKeys", () => {
  it("keys the inbox by its endpoint, so invalidating it refreshes the open clarifications", () => {
    expect(pendingClarificationKeys.all).toEqual(["/api/tasks/clarify-alternative"]);
  });
});
