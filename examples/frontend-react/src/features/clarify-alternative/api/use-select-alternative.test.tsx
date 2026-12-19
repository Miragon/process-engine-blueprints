import { http, HttpResponse } from "msw";
import { afterEach, describe, expect, it, vi } from "vitest";
import { leasingApplicationKeys } from "@/entities/leasing-application";
import { pendingClarificationKeys } from "@/entities/user-task";
import { getSelectAlternativeUrl } from "@/shared/api/generated/endpoints";
import { de } from "@/shared/i18n";
import { act, renderHookWithProviders, server, waitFor } from "@/shared/testing";
import { toast } from "@/shared/ui";
import { useSelectAlternativeAction } from "./use-select-alternative";

const decision = { applicationId: "app-1", data: { alternativeFound: true, bikeId: "BIKE-900" } };

function answer(status: number) {
  server.use(
    http.post(`*${getSelectAlternativeUrl("app-1")}`, () => new HttpResponse(null, { status })),
  );
}

describe("useSelectAlternativeAction", () => {
  afterEach(() => vi.restoreAllMocks());

  it("resolves the clarification, refreshes the case and the inbox, and hands back", async () => {
    answer(202);
    const success = vi.spyOn(toast, "success");
    const onResolved = vi.fn<() => void>();
    const { result, queryClient } = renderHookWithProviders(() =>
      useSelectAlternativeAction("app-1", onResolved),
    );
    const invalidate = vi.spyOn(queryClient, "invalidateQueries");

    act(() => result.current.mutate(decision));

    await waitFor(() => expect(onResolved).toHaveBeenCalledOnce());
    expect(success).toHaveBeenCalledWith(de.clarify.successToast);
    expect(invalidate).toHaveBeenCalledWith({ queryKey: leasingApplicationKeys.all });
    expect(invalidate).toHaveBeenCalledWith({ queryKey: leasingApplicationKeys.detail("app-1") });
    expect(invalidate).toHaveBeenCalledWith({ queryKey: pendingClarificationKeys.all });
  });

  it("confirms the decision also when nobody waits for it", async () => {
    answer(202);
    const success = vi.spyOn(toast, "success");
    const { result } = renderHookWithProviders(() => useSelectAlternativeAction("app-1"));

    act(() => result.current.mutate(decision));

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(success).toHaveBeenCalledWith(de.clarify.successToast);
  });

  it("reports a failed request", async () => {
    answer(500);
    const error = vi.spyOn(toast, "error");
    const { result } = renderHookWithProviders(() => useSelectAlternativeAction("app-1"));

    act(() => result.current.mutate(decision));

    await waitFor(() => expect(error).toHaveBeenCalledWith(de.clarify.errorToast));
  });
});
