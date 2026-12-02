package io.miragon.blueprint.adapter.inbound.workflow

import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi
import io.miragon.blueprint.adapter.process.LeasingApplicationAggregate
import io.vanillabp.spi.service.WorkflowService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class BikeLeasingWorkflowTest {

    private val task = SendContractTask::class.java

    @Test
    fun `every workflow task inherits the binding to the leasing process and its called process`() {
        // when
        val workflowService = task.getAnnotation(WorkflowService::class.java)

        // then
        assertThat(workflowService.workflowAggregateClass.java).isEqualTo(LeasingApplicationAggregate::class.java)
        assertThat(workflowService.bpmnProcess.bpmnProcessId)
            .isEqualTo(BikeLeasingProcessProcessApi.PROCESS_ID.value)
        assertThat(workflowService.secondaryBpmnProcesses.map { it.bpmnProcessId })
            .containsExactly(CancelBikeOrderProcessApi.PROCESS_ID.value)
    }
}
