import { describe, expect, it } from "vitest";
import { de } from "@/shared/i18n";
import { bikeOptionLabel } from "./bike-option";

describe("bike option label", () => {
  const bike = { bikeId: "BIKE-900", model: "Gravel Explorer 900", available: true };

  it("is the model of an available bike", () => {
    expect(bikeOptionLabel(bike, de)).toBe("Gravel Explorer 900");
  });

  it("marks an unavailable bike", () => {
    expect(bikeOptionLabel({ ...bike, available: false }, de)).toBe(
      `Gravel Explorer 900 (${de.submit.bikeUnavailableSuffix})`,
    );
  });
});
