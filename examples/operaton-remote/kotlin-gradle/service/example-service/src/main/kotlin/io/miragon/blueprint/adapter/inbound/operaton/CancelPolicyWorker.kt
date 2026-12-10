package io.miragon.blueprint.adapter.inbound.operaton

import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.application.port.inbound.CancelInsurancePolicyUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import io.miragon.blueprint.adapter.process.ServiceTasks
import org.operaton.bpm.client.spring.annotation.ExternalTaskSubscription
import org.operaton.bpm.client.task.ExternalTask
import org.springframework.stereotype.Component

@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_CANCEL_POLICY)
class CancelPolicyWorker(
    private val useCase: CancelInsurancePolicyUseCase,
    private val operations: IdempotentOperationExecutor,
) : BaseExternalTaskWorker() {

    override fun executeTask(externalTask: ExternalTask): Outcome {
        val id = ApplicationId.of(externalTask.businessKey)
        operations.runOnce(OperationId.of(id, externalTask.activityInstanceId)) { useCase.cancelPolicy(id) }
        return Outcome.Completed()
    }
}
