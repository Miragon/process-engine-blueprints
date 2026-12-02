import { test as base } from "@playwright/test";
import { engine } from "./engines";

export const test = base.extend<{ engineReady: void }>({
  engineReady: [
    async ({ request }, use) => {
      await engine.beforeTest(request);
      await use();
    },
    { auto: true },
  ],
});

export { expect } from "@playwright/test";
