package io.camunda.fixture;

/** Stands in for the engine's own client, which only VanillaBP may use. */
public record CamundaClient(String gatewayAddress) {
}
