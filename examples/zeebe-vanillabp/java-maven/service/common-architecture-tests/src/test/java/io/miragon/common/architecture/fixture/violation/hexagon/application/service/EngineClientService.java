package io.miragon.common.architecture.fixture.violation.hexagon.application.service;

import io.camunda.fixture.CamundaClient;

/** Breaks the engine is reached only through VanillaBP. */
public record EngineClientService(CamundaClient camundaClient) {
}
