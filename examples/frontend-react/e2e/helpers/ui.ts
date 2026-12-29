import { expect, type APIRequestContext, type Page } from "@playwright/test";
import { randomUUID } from "node:crypto";

export interface ApplicationInput {
  name: string;
  email: string;
  age: number;
  income: number;
  /** The bike model label shown in the picker, e.g. "Gravel Explorer 900" or "Mountain Trail 600". */
  bikeModel: string;
}

/** The inbox shows only the customer name, so a retry must not reuse the name of the attempt before. */
export function uniqueCustomerName(name: string): string {
  return `${name} ${randomUUID()}`;
}

/**
 * Fills and submits the customer-portal submit form, then returns the new application id read from
 * the detail URL the app navigates to.
 */
export async function submitApplication(page: Page, input: ApplicationInput): Promise<string> {
  await page.goto("/antraege/neu");
  // Required fields render a trailing "*" in their label, so match by prefix, not exact.
  await page.getByLabel(/^name/i).fill(input.name);
  await page.getByLabel(/^e-mail/i).fill(input.email);
  await page.getByLabel(/^alter/i).fill(String(input.age));
  await page.getByLabel(/nettoeinkommen/i).fill(String(input.income));

  await page.getByRole("combobox").click();
  await page.getByRole("option", { name: input.bikeModel }).click();

  await page.getByRole("button", { name: /antrag absenden/i }).click();

  await page.waitForURL(/\/antraege\/[0-9a-f-]{36}$/i, { timeout: 15_000 });
  const applicationId = page.url().match(/\/antraege\/([0-9a-f-]{36})/i)?.[1];
  if (!applicationId) throw new Error("expected to land on the detail page");
  return applicationId;
}

export async function submitCustomBuildThroughApi(
  page: Page,
  request: APIRequestContext,
  input: Omit<ApplicationInput, "bikeModel">,
): Promise<string> {
  const response = await request.post("/api/bike-leasing", {
    data: {
      customerName: input.name,
      email: input.email,
      age: input.age,
      monthlyNetIncome: input.income,
      bikeId: "BIKE-CUSTOM",
    },
  });
  expect(response.ok()).toBeTruthy();
  const { applicationId } = (await response.json()) as { applicationId: string };
  await page.goto(`/antraege/${applicationId}`);
  return applicationId;
}

/** Signs once the contract is issued: the button is there earlier, but the backend answers 409 until then. */
export async function signContract(page: Page): Promise<void> {
  await expect(page.getByRole("term").filter({ hasText: "vertragsnummer" })).toBeVisible({
    timeout: 15_000,
  });
  await page.getByRole("button", { name: /vertrag unterschreiben/i }).click();
}

export async function openClarification(page: Page, customerName: string): Promise<void> {
  await page.goto("/aufgaben");
  await page
    .getByRole("row")
    .filter({ hasText: customerName })
    .getByRole("button", { name: /klären/i })
    .click();
}

/** Waits until the backend took the decision, so leaving the inbox cannot cancel the request. */
export async function expectClarificationAccepted(page: Page): Promise<void> {
  await expect(page.getByText("die klärung wurde übernommen.")).toBeVisible();
}

/**
 * Waits for the detail page's status badge to show the expected German status label.
 * The progress rail lists every milestone from the start, so a label inside it proves nothing.
 */
export async function expectStatus(page: Page, label: string): Promise<void> {
  const outsideProgressRail = page.locator(":not(li *)");
  await expect(page.getByText(label, { exact: true }).and(outsideProgressRail)).toBeVisible({
    timeout: 20_000,
  });
}
