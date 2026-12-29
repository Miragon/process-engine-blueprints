import { expect, request as playwrightRequest, type APIRequestContext } from "@playwright/test";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import type { Engine } from "./engine";

const ORCHESTRATION_CLUSTER = process.env.ENGINE_URL ?? "http://localhost:8209/v2";
const TIMER_JUMP_MILLIS = 15 * 24 * 60 * 60 * 1000;
const PROCESS_DEFINITION_ID = "bikeLeasingProcess";
const CLOCK_TICK_MILLIS = 1_000;
const OFFSET_FILE = join(tmpdir(), "frontend-react-e2e-zeebe-clock-offset");

let clockOffsetMillis = existsSync(OFFSET_FILE) ? Number(readFileSync(OFFSET_FILE, "utf8")) : 0;
let ticker: NodeJS.Timeout | undefined;

async function pinClockToOffset(request: APIRequestContext) {
  const pinned = await request.put(`${ORCHESTRATION_CLUSTER}/clock`, {
    data: { timestamp: Date.now() + clockOffsetMillis },
  });
  expect(pinned.status()).toBe(204);
}

async function advanceClock(request: APIRequestContext, millis: number) {
  clockOffsetMillis += millis;
  writeFileSync(OFFSET_FILE, String(clockOffsetMillis));
  await pinClockToOffset(request);
}

async function keepClockTicking() {
  if (ticker) return;
  const ticking = await playwrightRequest.newContext();
  ticker = setInterval(
    () => void pinClockToOffset(ticking).catch(() => undefined),
    CLOCK_TICK_MILLIS,
  );
  ticker.unref();
}

async function search<T>(request: APIRequestContext, path: string, filter: object): Promise<T[]> {
  const response = await request.post(`${ORCHESTRATION_CLUSTER}/${path}/search`, {
    data: { filter },
  });
  expect(response.ok()).toBeTruthy();
  return ((await response.json()) as { items: T[] }).items;
}

const applicationVariable = (applicationId: string) => ({
  name: "applicationId",
  value: JSON.stringify(applicationId),
});

/**
 * Reads the variables from the task's scope, like the backend's inbox and task completion do.
 * A search with `processInstanceVariables` finds the task up to a second before they can read them.
 */
async function belongsToApplication(
  request: APIRequestContext,
  userTaskKey: string,
  applicationId: string,
): Promise<boolean> {
  const variables = await search<{ name: string; value: string }>(
    request,
    `user-tasks/${userTaskKey}/variables`,
    {},
  );
  const expected = applicationVariable(applicationId);
  return variables.some(({ name, value }) => name === expected.name && value === expected.value);
}

async function processInstanceKey(
  request: APIRequestContext,
  applicationId: string,
): Promise<string> {
  let key = "";
  await expect(async () => {
    const instances = await search<{ processInstanceKey: string }>(request, "process-instances", {
      processDefinitionId: PROCESS_DEFINITION_ID,
      variables: [applicationVariable(applicationId)],
    });
    const [instance] = instances;
    if (!instance) throw new Error(`no instance for ${applicationId}`);
    key = instance.processInstanceKey;
  }).toPass({ timeout: 15_000 });
  return key;
}

async function waitForWaitState(
  request: APIRequestContext,
  applicationId: string,
  activityId: string,
) {
  const key = await processInstanceKey(request, applicationId);
  await expect(async () => {
    const elements = await search(request, "element-instances", {
      processInstanceKey: key,
      elementId: activityId,
      state: "ACTIVE",
    });
    expect(elements.length, `not yet parked at ${activityId}`).toBeGreaterThan(0);
  }).toPass({ timeout: 15_000 });
}

export const zeebe: Engine = {
  waitForWaitState,

  async fireTimer(request, applicationId, activityId) {
    const key = await processInstanceKey(request, applicationId);
    await expect(async () => {
      await advanceClock(request, TIMER_JUMP_MILLIS);
      const fired = await search(request, "element-instances", {
        processInstanceKey: key,
        elementId: activityId,
        state: "COMPLETED",
      });
      expect(fired.length, `timer ${activityId} has not fired`).toBeGreaterThan(0);
    }).toPass({ timeout: 30_000, intervals: [1_000] });
    await keepClockTicking();
  },

  async waitForTask(request, applicationId, taskDefinitionKey) {
    await expect(async () => {
      const openTasks = await search<{ userTaskKey: string }>(request, "user-tasks", {
        elementId: taskDefinitionKey,
        state: "CREATED",
      });
      const matches = await Promise.all(
        openTasks.map((task) => belongsToApplication(request, task.userTaskKey, applicationId)),
      );
      expect(matches, `task ${taskDefinitionKey} not yet waiting`).toContain(true);
    }).toPass({ timeout: 15_000 });
  },

  async beforeTest() {
    if (clockOffsetMillis > 0) await keepClockTicking();
  },
};
