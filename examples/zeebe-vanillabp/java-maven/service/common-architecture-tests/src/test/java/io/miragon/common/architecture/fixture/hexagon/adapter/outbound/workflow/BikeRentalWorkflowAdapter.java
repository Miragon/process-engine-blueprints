package io.miragon.common.architecture.fixture.hexagon.adapter.outbound.workflow;

import io.vanillabp.fixture.WorkflowService;

/** A workflow adapter may use VanillaBP. */
public record BikeRentalWorkflowAdapter(WorkflowService workflowService) {
}
