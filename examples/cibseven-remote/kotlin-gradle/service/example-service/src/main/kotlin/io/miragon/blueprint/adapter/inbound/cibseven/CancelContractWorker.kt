package io.miragon.blueprint.adapter.inbound.cibseven

import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.application.port.inbound.CancelContractUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import io.miragon.blueprint.adapter.process.ServiceTasks
import org.cibseven.bpm.client.spring.annotation.ExternalTaskSubscription
import org.cibseven.bpm.client.task.ExternalTask
import org.springframework.stereotype.Component

@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_CANCEL_CONTRACT)
class CancelContractWorker(
    private val useCase: CancelContractUseCase,
    private val operations: IdempotentOperationExecutor,
) : BaseExternalTaskWorker() {

    override fun executeTask(externalTask: ExternalTask): Outcome {
        val id = ApplicationId.of(externalTask.businessKey)
        operations.runOnce(OperationId.of(id, externalTask.activityInstanceId)) { useCase.cancelContract(id) }
        return Outcome.Completed()
    }
}
