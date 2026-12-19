import { afterAll, afterEach, beforeAll, vi } from "vitest";
import { server } from "./msw-server";

// jsdom lacks the pointer/scroll APIs Radix primitives (Select, Dialog) probe; polyfill them so
// component interactions work in tests.
if (typeof window !== "undefined") {
  window.HTMLElement.prototype.scrollIntoView = vi.fn<HTMLElement["scrollIntoView"]>();
  window.HTMLElement.prototype.hasPointerCapture = vi.fn<HTMLElement["hasPointerCapture"]>(
    () => false,
  );
  window.HTMLElement.prototype.releasePointerCapture =
    vi.fn<HTMLElement["releasePointerCapture"]>();
  window.HTMLElement.prototype.setPointerCapture = vi.fn<HTMLElement["setPointerCapture"]>();
  if (!window.ResizeObserver) {
    window.ResizeObserver = class {
      observe() {}
      unobserve() {}
      disconnect() {}
    };
  }
}

// Start the MSW server for the whole test run; reset per test so `server.use(...)` overrides don't leak.
beforeAll(() => server.listen({ onUnhandledFrame: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());
