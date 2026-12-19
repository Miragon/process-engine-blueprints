import { http, HttpResponse } from "msw";
import { afterEach, describe, expect, it, vi } from "vitest";
import { leasingApplicationKeys } from "@/entities/leasing-application";
import { getWithdrawApplicationUrl } from "@/shared/api/generated/endpoints";
import { de } from "@/shared/i18n";
import { act, renderHookWithProviders, server, waitFor } from "@/shared/testing";
import { toast } from "@/shared/ui";
import { useWithdrawApplicationAction } from "./use-withdraw-application";

function answer(status: number) {
  server.use(
    http.post(`*${getWithdrawApplicationUrl("app-1")}`, () => new HttpResponse(null, { status })),
  );
}

describe("useWithdrawApplicationAction", () => {
  afterEach(() => vi.restoreAllMocks());

  it("withdraws the application, refreshes the list and the case, and confirms it", async () => {
    answer(202);
    const success = vi.spyOn(toast, "success");
    const { result, queryClient } = renderHookWithProviders(() =>
      useWithdrawApplicationAction("app-1"),
    );
    const invalidate = vi.spyOn(queryClient, "invalidateQueries");

    act(() => result.current.mutate({ applicationId: "app-1" }));

    await waitFor(() => expect(success).toHaveBeenCalledWith(de.actions.withdrawSuccess));
    expect(invalidate).toHaveBeenCalledWith({ queryKey: leasingApplicationKeys.all });
    expect(invalidate).toHaveBeenCalledWith({ queryKey: leasingApplicationKeys.detail("app-1") });
  });

  it("reports a failed request", async () => {
    answer(500);
    const error = vi.spyOn(toast, "error");
    const { result } = renderHookWithProviders(() => useWithdrawApplicationAction("app-1"));

    act(() => result.current.mutate({ applicationId: "app-1" }));

    await waitFor(() => expect(error).toHaveBeenCalledWith(de.actions.error));
  });
});
