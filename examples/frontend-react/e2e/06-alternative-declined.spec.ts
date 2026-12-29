import { test } from "./test";
import { engine } from "./engines";
import {
  expectClarificationAccepted,
  expectStatus,
  openClarification,
  signContract,
  submitApplication,
  uniqueCustomerName,
} from "./helpers/ui";

// Mirrors bruno/08-alternative-declined: submit BIKE-OOS -> sign -> decline the alternative from the
// /aufgaben inbox -> the contract is reversed and the case ends storniert, with no order to cancel.
test("alternative declined: declining from the inbox cancels the leasing", async ({
  page,
  request,
}) => {
  const customerName = uniqueCustomerName("Dana Decline");
  const applicationId = await submitApplication(page, {
    name: customerName,
    email: "dana@example.com",
    age: 35,
    income: 3500,
    bikeModel: "Mountain Trail 600", // BIKE-OOS
  });

  await signContract(page);

  // The order finds BIKE-OOS unavailable and parks on the clarify-alternative task. Decline it from
  // the back-office inbox.
  await engine.waitForTask(request, applicationId, "userTask_clarifyAlternative");
  await openClarification(page, customerName);
  await page.getByRole("button", { name: /keine alternative/i }).click();
  await expectClarificationAccepted(page);

  await page.goto(`/antraege/${applicationId}`);
  await expectStatus(page, "storniert");
});
