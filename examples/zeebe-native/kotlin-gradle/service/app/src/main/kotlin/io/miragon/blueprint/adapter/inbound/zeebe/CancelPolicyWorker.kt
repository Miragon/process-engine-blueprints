package io.miragon.blueprint.adapter.inbound.zeebe

import io.camunda.client.annotation.JobWorker
import io.camunda.client.annotation.Variable
import io.camunda.client.api.response.ActivatedJob
import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.adapter.process.ServiceTasks
import io.miragon.blueprint.application.port.inbound.CancelInsurancePolicyUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Component

@Component
class CancelPolicyWorker(
    private val useCase: CancelInsurancePolicyUseCase,
    private val operations: IdempotentOperationExecutor,
) {

    @JobWorker(type = ServiceTasks.MIRAVELO_CANCEL_POLICY)
    fun handle(job: ActivatedJob, @Variable applicationId: String) {
        val id = ApplicationId.of(applicationId)
        operations.runOnce(OperationId.of(id, job.elementId, job.elementInstanceKey)) { useCase.cancelPolicy(id) }
    }
}
