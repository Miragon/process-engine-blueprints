package io.miragon.blueprint.adapter.inbound.workflow;

import io.miragon.blueprint.adapter.process.LeasingApplicationAggregate;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowService;

@WorkflowService(
        workflowAggregateClass = LeasingApplicationAggregate.class,
        bpmnProcess = @BpmnProcess(bpmnProcessId = "bikeLeasingProcess"),
        secondaryBpmnProcesses = @BpmnProcess(bpmnProcessId = "cancelBikeOrder"))
public abstract class BikeLeasingWorkflow {
}
