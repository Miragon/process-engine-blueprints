package io.miragon.blueprint.adapter.inbound.operaton

import io.miragon.blueprint.application.port.inbound.CancelContractUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import io.miragon.blueprint.adapter.process.ServiceTasks
import org.operaton.bpm.client.spring.annotation.ExternalTaskSubscription
import org.operaton.bpm.client.task.ExternalTask
import org.springframework.stereotype.Component

@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_CANCEL_CONTRACT)
class CancelContractWorker(
    private val useCase: CancelContractUseCase,
) : BaseExternalTaskWorker() {

    override fun executeTask(externalTask: ExternalTask): Outcome {
        val id = ApplicationId.of(externalTask.businessKey)
        useCase.cancelContract(id, OperationId.of(id, externalTask.activityInstanceId))
        return Outcome.Completed()
    }
}
