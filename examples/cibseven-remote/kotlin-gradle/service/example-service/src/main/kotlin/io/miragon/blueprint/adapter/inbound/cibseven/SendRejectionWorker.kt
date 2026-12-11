package io.miragon.blueprint.adapter.inbound.cibseven

import io.miragon.blueprint.application.port.inbound.RejectApplicationUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import io.miragon.blueprint.adapter.process.ServiceTasks
import org.cibseven.bpm.client.spring.annotation.ExternalTaskSubscription
import org.cibseven.bpm.client.task.ExternalTask
import org.springframework.stereotype.Component

@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_SEND_REJECTION)
class SendRejectionWorker(
    private val useCase: RejectApplicationUseCase,
) : BaseExternalTaskWorker() {

    override fun executeTask(externalTask: ExternalTask): Outcome {
        val id = ApplicationId.of(externalTask.businessKey)
        useCase.reject(id, OperationId.of(id, externalTask.activityInstanceId))
        return Outcome.Completed()
    }
}
