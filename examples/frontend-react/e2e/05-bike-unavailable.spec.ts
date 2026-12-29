import { expect, test } from "./test";
import {
  expectClarificationAccepted,
  expectStatus,
  openClarification,
  signContract,
  submitApplication,
  uniqueCustomerName,
} from "./helpers/ui";
import { engine } from "./engines";

// Mirrors bruno/05-bike-unavailable: submit BIKE-OOS -> sign -> resolve via the /aufgaben inbox
// choosing an available bike -> report handover -> fire withdrawal timer -> aktiv, and the bike is
// now the chosen alternative.
test("bike unavailable: resolve the clarification from the inbox and go active", async ({
  page,
  request,
}) => {
  const customerName = uniqueCustomerName("Erin Restock");
  const applicationId = await submitApplication(page, {
    name: customerName,
    email: "erin@example.com",
    age: 35,
    income: 3500,
    bikeModel: "Mountain Trail 600", // BIKE-OOS
  });

  await signContract(page);

  // The order finds BIKE-OOS unavailable and parks on the clarify-alternative task. Resolve it from
  // the back-office inbox by choosing an available bike.
  await engine.waitForTask(request, applicationId, "userTask_clarifyAlternative");
  await openClarification(page, customerName);
  await page.getByRole("combobox").click();
  await page.getByRole("option", { name: "Gravel Explorer 900" }).click();
  await page.getByRole("button", { name: /alternative bestätigen/i }).click();
  await expectClarificationAccepted(page);

  // Back on the detail page, the re-order now succeeds; wait for ORDERED, then report the handover.
  await page.goto(`/antraege/${applicationId}`);
  await expectStatus(page, "bestellt");
  await page.getByRole("button", { name: /übergabe melden/i }).click();
  await engine.fireTimer(request, applicationId, "event_withdrawalPeriodElapsed");

  await expectStatus(page, "aktiv");
  // ...and the case now carries the chosen alternative bike.
  await expect(page.getByText("Gravel Explorer 900").first()).toBeVisible();
});
