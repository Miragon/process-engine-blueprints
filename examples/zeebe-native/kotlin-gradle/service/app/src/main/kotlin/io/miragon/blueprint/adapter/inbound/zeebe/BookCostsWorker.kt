package io.miragon.blueprint.adapter.inbound.zeebe

import io.camunda.client.annotation.JobWorker
import io.camunda.client.annotation.Variable
import io.camunda.client.api.response.ActivatedJob
import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.adapter.process.ServiceTasks
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Component

@Component
class BookCostsWorker(
    private val useCase: BookCancellationCostsUseCase,
    private val operations: IdempotentOperationExecutor,
) {

    @JobWorker(type = ServiceTasks.MIRAVELO_BOOK_COSTS)
    fun handle(job: ActivatedJob, @Variable orderId: String) {
        val id = OrderId(orderId)
        operations.runOnce(OperationId.of(id, job.elementId, job.elementInstanceKey)) { useCase.bookCosts(id) }
    }
}
