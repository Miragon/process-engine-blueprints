package io.miragon.blueprint.adapter.inbound.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi;
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi;
import io.miragon.blueprint.adapter.process.LeasingApplicationAggregate;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowService;
import org.junit.jupiter.api.Test;

class BikeLeasingWorkflowTest {

    private final Class<SendContractTask> task = SendContractTask.class;

    @Test
    void everyWorkflowTaskInheritsTheBindingToTheLeasingProcessAndItsCalledProcess() {
        // when
        WorkflowService workflowService = task.getAnnotation(WorkflowService.class);

        // then
        assertThat(workflowService.workflowAggregateClass()).isEqualTo(LeasingApplicationAggregate.class);
        assertThat(workflowService.bpmnProcess().bpmnProcessId())
                .isEqualTo(BikeLeasingProcessProcessApi.PROCESS_ID.getValue());
        assertThat(workflowService.secondaryBpmnProcesses())
                .extracting(BpmnProcess::bpmnProcessId)
                .containsExactly(CancelBikeOrderProcessApi.PROCESS_ID.getValue());
    }
}
