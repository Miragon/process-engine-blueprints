package io.miragon.common.architecture.fixture.hexagon.adapter.process;

import io.vanillabp.fixture.WorkflowService;

/** The workflow aggregate may live in adapter.process and use VanillaBP. */
public record BikeRentalAggregate(WorkflowService workflowService) {
}
