import { http, HttpResponse } from "msw";
import { afterEach, describe, expect, it, vi } from "vitest";
import { leasingApplicationKeys } from "@/entities/leasing-application";
import { getSubmitLeasingRequestUrl } from "@/shared/api/generated/endpoints";
import { de } from "@/shared/i18n";
import { act, renderHookWithProviders, server, waitFor } from "@/shared/testing";
import { toast } from "@/shared/ui";
import { useSubmitLeasingRequestAction } from "./use-submit-leasing-request";

const request = {
  data: {
    customerName: "Alice Rider",
    email: "alice@example.com",
    age: 35,
    monthlyNetIncome: 3500,
    bikeId: "BIKE-900",
  },
};

describe("useSubmitLeasingRequestAction", () => {
  afterEach(() => vi.restoreAllMocks());

  it("creates the application, refreshes the list and hands the new id back", async () => {
    server.use(
      http.post(`*${getSubmitLeasingRequestUrl()}`, () =>
        HttpResponse.json({ applicationId: "app-9" }, { status: 201 }),
      ),
    );
    const success = vi.spyOn(toast, "success");
    const onCreated = vi.fn<(applicationId: string) => void>();
    const { result, queryClient } = renderHookWithProviders(() =>
      useSubmitLeasingRequestAction(onCreated),
    );
    const invalidate = vi.spyOn(queryClient, "invalidateQueries");

    act(() => result.current.mutate(request));

    await waitFor(() => expect(onCreated).toHaveBeenCalledWith("app-9"));
    expect(success).toHaveBeenCalledWith(de.submit.successToast);
    expect(invalidate).toHaveBeenCalledWith({ queryKey: leasingApplicationKeys.all });
  });

  it("reports a failed request and creates nothing", async () => {
    server.use(
      http.post(`*${getSubmitLeasingRequestUrl()}`, () => new HttpResponse(null, { status: 500 })),
    );
    const error = vi.spyOn(toast, "error");
    const onCreated = vi.fn<(applicationId: string) => void>();
    const { result } = renderHookWithProviders(() => useSubmitLeasingRequestAction(onCreated));

    act(() => result.current.mutate(request));

    await waitFor(() => expect(error).toHaveBeenCalledWith(de.submit.errorToast));
    expect(onCreated).not.toHaveBeenCalled();
  });
});
