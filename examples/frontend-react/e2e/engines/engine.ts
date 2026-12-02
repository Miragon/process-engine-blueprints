import type { APIRequestContext } from "@playwright/test";

export interface Engine {
  fireTimer(request: APIRequestContext, applicationId: string, activityId: string): Promise<void>;
  waitForWaitState(
    request: APIRequestContext,
    applicationId: string,
    activityId: string,
  ): Promise<void>;
  waitForTask(
    request: APIRequestContext,
    applicationId: string,
    taskDefinitionKey: string,
  ): Promise<void>;
  beforeTest(request: APIRequestContext): Promise<void>;
}
