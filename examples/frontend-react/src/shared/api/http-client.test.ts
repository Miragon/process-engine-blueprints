import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { server } from "@/shared/testing";
import { HttpError, httpClient } from "./http-client";

describe("httpClient", () => {
  it("returns the parsed JSON body", async () => {
    server.use(http.get("*/test/json", () => HttpResponse.json({ status: "RECEIVED" })));
    await expect(httpClient("/test/json")).resolves.toEqual({ status: "RECEIVED" });
  });

  it("returns a body that is not JSON as text, and an empty body as undefined", async () => {
    server.use(
      http.get("*/test/text", () => HttpResponse.text("accepted")),
      http.get("*/test/empty", () => new HttpResponse(null, { status: 202 })),
    );
    await expect(httpClient("/test/text")).resolves.toBe("accepted");
    await expect(httpClient("/test/empty")).resolves.toBeUndefined();
  });

  it("throws an HttpError with the status and the problem detail", async () => {
    const problem = { title: "Conflict", detail: "the application is already signed" };
    server.use(http.get("*/test/conflict", () => HttpResponse.json(problem, { status: 409 })));

    const failure = httpClient("/test/conflict");

    await expect(failure).rejects.toBeInstanceOf(HttpError);
    await expect(failure).rejects.toMatchObject({
      name: "HttpError",
      message: "Request failed with status 409",
      status: 409,
      problem,
    });
  });
});
