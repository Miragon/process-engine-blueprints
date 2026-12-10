package io.miragon.blueprint.adapter.inbound.operaton

import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.application.port.inbound.SendSignatureReminderUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import io.miragon.blueprint.adapter.process.ServiceTasks
import org.operaton.bpm.client.spring.annotation.ExternalTaskSubscription
import org.operaton.bpm.client.task.ExternalTask
import org.springframework.stereotype.Component

@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_SEND_REMINDER_MAIL)
class SendReminderMailWorker(
    private val useCase: SendSignatureReminderUseCase,
    private val operations: IdempotentOperationExecutor,
) : BaseExternalTaskWorker() {

    override fun executeTask(externalTask: ExternalTask): Outcome {
        val id = ApplicationId.of(externalTask.businessKey)
        operations.runOnce(OperationId.of(id, externalTask.activityInstanceId)) { useCase.sendSignatureReminder(id) }
        return Outcome.Completed()
    }
}
