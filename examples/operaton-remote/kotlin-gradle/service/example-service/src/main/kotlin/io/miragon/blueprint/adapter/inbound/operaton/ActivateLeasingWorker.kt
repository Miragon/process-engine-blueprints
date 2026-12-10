package io.miragon.blueprint.adapter.inbound.operaton

import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.application.port.inbound.ActivateLeasingUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import io.miragon.blueprint.adapter.process.ServiceTasks
import org.operaton.bpm.client.spring.annotation.ExternalTaskSubscription
import org.operaton.bpm.client.task.ExternalTask
import org.springframework.stereotype.Component

/**
 * Flips the read model to ACTIVE once the withdrawal period has elapsed (serviceTask_activateLeasing →
 * endEvent_leasingActive). The embedded blueprint runs this from a message-end-event delegate; the
 * remote engine cannot reach into the worker's database, so activation is its own external service
 * task handled here — the idiomatic remote counterpart.
 */
@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_ACTIVATE_LEASING)
class ActivateLeasingWorker(
    private val useCase: ActivateLeasingUseCase,
    private val operations: IdempotentOperationExecutor,
) : BaseExternalTaskWorker() {

    override fun executeTask(externalTask: ExternalTask): Outcome {
        val id = ApplicationId.of(externalTask.businessKey)
        operations.runOnce(OperationId.of(id, externalTask.activityInstanceId)) { useCase.activate(id) }
        return Outcome.Completed()
    }
}
