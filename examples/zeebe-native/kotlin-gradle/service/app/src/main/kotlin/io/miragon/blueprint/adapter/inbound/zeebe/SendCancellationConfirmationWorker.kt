package io.miragon.blueprint.adapter.inbound.zeebe

import io.camunda.client.annotation.JobWorker
import io.camunda.client.annotation.Variable
import io.camunda.client.api.response.ActivatedJob
import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.adapter.process.ServiceTasks
import io.miragon.blueprint.application.port.inbound.SendCancellationConfirmationUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Component

@Component
class SendCancellationConfirmationWorker(
    private val useCase: SendCancellationConfirmationUseCase,
    private val operations: IdempotentOperationExecutor,
) {

    @JobWorker(type = ServiceTasks.MIRAVELO_SEND_CANCELLATION_CONFIRMATION)
    fun handle(job: ActivatedJob, @Variable applicationId: String) {
        val id = ApplicationId.of(applicationId)
        operations.runOnce(OperationId.of(id, job.elementId, job.elementInstanceKey)) { useCase.sendCancellationConfirmation(id) }
    }
}
