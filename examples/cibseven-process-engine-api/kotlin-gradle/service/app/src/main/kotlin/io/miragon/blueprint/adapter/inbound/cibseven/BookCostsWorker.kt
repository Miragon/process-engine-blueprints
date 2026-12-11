package io.miragon.blueprint.adapter.inbound.cibseven

import dev.bpmcrafters.processengine.worker.ProcessEngineWorker
import dev.bpmcrafters.processengine.worker.Variable
import io.miragon.blueprint.adapter.process.ServiceTasks
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase
import io.miragon.blueprint.domain.bike.OrderId
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/** Consumes the `bookCosts` external task of the `cancelBikeOrder` sub-process. */
@Component
class BookCostsWorker(
    private val useCase: BookCancellationCostsUseCase,
) {

    @Transactional
    @ProcessEngineWorker(topic = ServiceTasks.BOOK_COSTS)
    fun bookCosts(@Variable orderId: String) {
        useCase.bookCosts(OrderId(orderId))
    }
}
