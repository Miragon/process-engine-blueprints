package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase
import io.miragon.blueprint.application.port.outbound.BikeDealerPort
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class BookCancellationCostsService(
    private val bikeDealer: BikeDealerPort,
    private val processedOperations: ProcessedOperationRepository,
) : BookCancellationCostsUseCase {

    override fun bookCosts(orderId: OrderId, operationId: OperationId) {
        if (processedOperations.exists(operationId)) return
        bikeDealer.bookCancellationCosts(orderId)
        processedOperations.save(operationId)
    }
}
