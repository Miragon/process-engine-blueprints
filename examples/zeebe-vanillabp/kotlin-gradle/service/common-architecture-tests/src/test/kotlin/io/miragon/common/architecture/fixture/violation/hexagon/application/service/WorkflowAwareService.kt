package io.miragon.common.architecture.fixture.violation.hexagon.application.service

import io.vanillabp.fixture.WorkflowService

/** Breaks VanillaBP is bound only in the workflow adapters. */
class WorkflowAwareService(
    val workflowService: WorkflowService,
)
