import { existsSync } from "node:fs";
import { defineConfig, devices } from "@playwright/test";

if (existsSync(".env")) process.loadEnvFile(".env");

/**
 * End-to-end tests live in ./e2e and drive the real React app against a running backend + engine.
 * They sit inside the package so Node resolves @playwright/test from node_modules.
 * The dev server runs on 5173 and forwards /api to BACKEND_URL (README).
 * The dev server is started by CI (or locally) before `npm run e2e`; set PLAYWRIGHT_BASE_URL to override.
 */
export default defineConfig({
  testDir: "./e2e",
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [["html", { open: "never" }], ["list"]] : "list",
  use: {
    baseURL: process.env.PLAYWRIGHT_BASE_URL ?? "http://localhost:5173",
    locale: "de-DE",
    trace: "on-first-retry",
  },
  // pre-merge runs chromium; the nightly cross-browser job selects firefox/webkit via --project.
  projects: [
    { name: "chromium", use: { ...devices["Desktop Chrome"] } },
    { name: "firefox", use: { ...devices["Desktop Firefox"] } },
    { name: "webkit", use: { ...devices["Desktop Safari"] } },
  ],
});
