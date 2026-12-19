import { http, HttpResponse } from "msw";
import { afterEach, describe, expect, it, vi } from "vitest";
import { leasingApplicationKeys } from "@/entities/leasing-application";
import { getClarifyReturnUrl } from "@/shared/api/generated/endpoints";
import { de } from "@/shared/i18n";
import { act, renderHookWithProviders, server, waitFor } from "@/shared/testing";
import { toast } from "@/shared/ui";
import { useClarifyReturnAction } from "./use-clarify-return";

function answer(status: number) {
  server.use(
    http.post(`*${getClarifyReturnUrl("app-1")}`, () => new HttpResponse(null, { status })),
  );
}

describe("useClarifyReturnAction", () => {
  afterEach(() => vi.restoreAllMocks());

  it("clarifies the return, refreshes the list and the case, and confirms it", async () => {
    answer(202);
    const success = vi.spyOn(toast, "success");
    const { result, queryClient } = renderHookWithProviders(() => useClarifyReturnAction("app-1"));
    const invalidate = vi.spyOn(queryClient, "invalidateQueries");

    act(() => result.current.mutate({ applicationId: "app-1" }));

    await waitFor(() => expect(success).toHaveBeenCalledWith(de.actions.clarifyReturnSuccess));
    expect(invalidate).toHaveBeenCalledWith({ queryKey: leasingApplicationKeys.all });
    expect(invalidate).toHaveBeenCalledWith({ queryKey: leasingApplicationKeys.detail("app-1") });
  });

  it("reports a failed request", async () => {
    answer(500);
    const error = vi.spyOn(toast, "error");
    const { result } = renderHookWithProviders(() => useClarifyReturnAction("app-1"));

    act(() => result.current.mutate({ applicationId: "app-1" }));

    await waitFor(() => expect(error).toHaveBeenCalledWith(de.actions.error));
  });
});
