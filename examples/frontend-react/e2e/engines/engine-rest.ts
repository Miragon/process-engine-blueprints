import { expect, type APIRequestContext } from "@playwright/test";
import type { Engine } from "./engine";

const ENGINE_REST = process.env.ENGINE_URL ?? "http://localhost:8081/engine-rest";

async function processInstanceId(
  request: APIRequestContext,
  applicationId: string,
): Promise<string> {
  const response = await request.get(
    `${ENGINE_REST}/process-instance?businessKey=${applicationId}`,
  );
  expect(response.ok()).toBeTruthy();
  const instances = (await response.json()) as Array<{ id: string }>;
  expect(instances.length, `no running instance for ${applicationId}`).toBeGreaterThan(0);
  return instances[0].id;
}

export const engineRest: Engine = {
  async fireTimer(request, applicationId, activityId) {
    const instanceId = await processInstanceId(request, applicationId);
    await expect(async () => {
      const jobs = await request.get(
        `${ENGINE_REST}/job?processInstanceId=${instanceId}&activityId=${activityId}&timers=true`,
      );
      const list = (await jobs.json()) as Array<{ id: string }>;
      expect(list.length, `timer ${activityId} not yet waiting`).toBeGreaterThan(0);
      const executed = await request.post(`${ENGINE_REST}/job/${list[0].id}/execute`);
      expect(executed.status()).toBe(204);
    }).toPass({ timeout: 15_000 });
  },

  async waitForWaitState(request, applicationId, activityId) {
    const instanceId = await processInstanceId(request, applicationId);
    await expect(async () => {
      const executions = await request.get(
        `${ENGINE_REST}/execution?processInstanceId=${instanceId}&activityId=${activityId}`,
      );
      const list = (await executions.json()) as Array<{ id: string }>;
      expect(list.length, `not yet parked at ${activityId}`).toBeGreaterThan(0);
    }).toPass({ timeout: 15_000 });
  },

  async waitForTask(request, applicationId, taskDefinitionKey) {
    await expect(async () => {
      const tasks = await request.get(
        `${ENGINE_REST}/task?processInstanceBusinessKey=${applicationId}&taskDefinitionKey=${taskDefinitionKey}`,
      );
      const list = (await tasks.json()) as Array<{ id: string }>;
      expect(list.length, `task ${taskDefinitionKey} not yet waiting`).toBeGreaterThan(0);
    }).toPass({ timeout: 15_000 });
  },

  async beforeTest() {},
};
