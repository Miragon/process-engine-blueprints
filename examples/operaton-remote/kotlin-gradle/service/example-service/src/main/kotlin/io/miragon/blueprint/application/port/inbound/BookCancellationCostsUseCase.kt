package io.miragon.blueprint.application.port.inbound

import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.operation.OperationId

/** Books the costs incurred by cancelling a placed order. */
fun interface BookCancellationCostsUseCase {
    fun bookCosts(orderId: OrderId, operationId: OperationId)
}
