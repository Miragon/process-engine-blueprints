import axe from "axe-core";
import { faker } from "@faker-js/faker";
import { http, HttpResponse } from "msw";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { renderWithProviders, screen, server, waitFor } from "@/shared/testing";
import { de } from "@/shared/i18n";
import { ApplicationDetailPage } from "@/pages/application-detail";
import { ApplicationListPage } from "@/pages/application-list";
import { SubmitApplicationPage } from "@/pages/submit-application";
import { TaskInboxPage } from "@/pages/task-inbox";
import { RouteErrorPage } from "@/pages/route-error";

/**
 * Accessibility guard: every page, rendered with data, has no violation axe-core can find of WCAG 2.1 A/AA or of
 * axe's best practices (heading order, named table headers, …). Colour contrast is left to the browser: jsdom has no
 * layout, so axe cannot compute it here.
 */
const AXE_RULE_TAGS = ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "best-practice"];

async function violationsIn(container: HTMLElement): Promise<string[]> {
  const result = await axe.run(container, {
    runOnly: { type: "tag", values: AXE_RULE_TAGS },
    rules: { "color-contrast": { enabled: false } },
  });
  return result.violations.flatMap((violation) =>
    violation.nodes.map((node) => `${violation.id}: ${violation.help} at ${node.target.join(" ")}`),
  );
}

async function renderSettled(ui: React.ReactElement): Promise<HTMLElement> {
  faker.seed(213);
  const { container, queryClient } = renderWithProviders(ui);
  await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  return container;
}

const noop = () => {};

describe("accessibility", () => {
  it("the application list has no violations", async () => {
    const container = await renderSettled(
      <ApplicationListPage status={null} onStatusChange={noop} onSelect={noop} onNew={noop} />,
    );
    expect(await violationsIn(container)).toEqual([]);
  });

  it("the application detail has no violations", async () => {
    server.use(
      http.get("*/api/bike-leasing/:id", () =>
        HttpResponse.json({
          applicationId: "app-1",
          customerName: "Alice Rider",
          email: "alice@example.com",
          age: 35,
          monthlyNetIncome: 3500,
          bikeId: "BIKE-900",
          bikeModel: "Gravel Explorer 900",
          status: "RECEIVED",
          orderId: null,
          contractId: null,
          createdAt: "2026-08-17T10:30:00",
        }),
      ),
    );
    const container = await renderSettled(<ApplicationDetailPage applicationId="app-1" />);
    expect(await violationsIn(container)).toEqual([]);
  });

  it("the submit form has no violations, also while it shows validation errors", async () => {
    const container = await renderSettled(<SubmitApplicationPage onCreated={noop} />);
    expect(await violationsIn(container)).toEqual([]);

    await userEvent.click(screen.getByRole("button", { name: de.submit.submit }));
    await screen.findAllByRole("alert");
    expect(await violationsIn(container)).toEqual([]);
  });

  it("the route error page has no violations", async () => {
    const container = await renderSettled(<RouteErrorPage onReload={noop} onHome={noop} />);
    expect(await violationsIn(container)).toEqual([]);
  });

  it("the task inbox has no violations", async () => {
    const container = await renderSettled(<TaskInboxPage />);
    expect(await violationsIn(container)).toEqual([]);
  });
});
