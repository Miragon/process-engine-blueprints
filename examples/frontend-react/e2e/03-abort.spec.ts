import { test } from "@playwright/test";
import { expectStatus, submitCustomBuildThroughApi } from "./helpers/ui";
import { waitForTask, waitForWaitState } from "./helpers/engine-rest";

// Mirrors bruno/03-abort: submit a custom build (not in the bike picker of every backend) -> sign -> withdraw -> the dealer cannot cancel the order
// -> confirm the return clarified -> storniert.
test("abort: withdrawing after signing cancels the leasing", async ({ page, request }) => {
  const applicationId = await submitCustomBuildThroughApi(page, request, {
    name: "Wanda Withdraw",
    email: "wanda@example.com",
    age: 33,
    income: 3200,
  });

  await page.getByRole("button", { name: /vertrag unterschreiben/i }).click();
  // Wait for the order to complete so the withdrawal saga has something to compensate.
  await expectStatus(page, "bestellt");
  // The "bestellt" badge is driven by an async projection and can race ahead of the engine actually
  // committing the order and registering its compensation boundary. Withdraw only once the instance
  // is parked at the post-order wait state, otherwise cancelBikeOrder — and the clarify-return task
  // this test completes below — is skipped and the case cancels straight to "storniert".
  await waitForWaitState(request, applicationId, "event_handoverReported");
  await page.getByRole("button", { name: /antrag zurückziehen/i }).click();

  await waitForTask(request, applicationId, "userTask_clarifyReturn");
  await page.getByRole("button", { name: /rücknahme geklärt/i }).click();

  await expectStatus(page, "storniert");
});
