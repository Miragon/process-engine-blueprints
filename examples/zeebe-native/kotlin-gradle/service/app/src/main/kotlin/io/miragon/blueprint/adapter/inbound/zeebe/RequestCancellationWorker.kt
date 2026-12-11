package io.miragon.blueprint.adapter.inbound.zeebe

import io.camunda.client.annotation.JobWorker
import io.camunda.client.annotation.Variable
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi.FlowNodes
import io.miragon.blueprint.adapter.process.ServiceTasks
import io.miragon.blueprint.application.port.inbound.RequestOrderCancellationUseCase
import io.miragon.blueprint.domain.bike.OrderId
import org.springframework.stereotype.Component

/**
 * Asks the dealer whether the order can be cancelled. The worker needs no operation log: the question changes
 * nothing at the dealer, and its answer has to reach the process on every delivery.
 */
@Component
class RequestCancellationWorker(
    private val useCase: RequestOrderCancellationUseCase,
) {

    // `orderId` is handed to the cancelBikeOrder sub-process by the calling activity.
    @JobWorker(type = ServiceTasks.MIRAVELO_REQUEST_CANCELLATION)
    fun handle(@Variable orderId: String): Map<String, Any> {
        val cancellationPossible = useCase.requestCancellation(OrderId(orderId))
        return mapOf(FlowNodes.ServiceTaskRequestCancellation.Variables.CANCELLATION_POSSIBLE.value to cancellationPossible)
    }
}
