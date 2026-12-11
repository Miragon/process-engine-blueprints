package io.miragon.blueprint.adapter.inbound.cibseven

import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.cibseven.bpm.client.task.ExternalTask
import org.cibseven.bpm.client.task.ExternalTaskService
import org.junit.jupiter.api.Test

class BookCostsWorkerTest {

    private val useCase = mockk<BookCancellationCostsUseCase>(relaxed = true)
    private val underTest = BookCostsWorker(useCase)

    private val task = mockk<ExternalTask>(relaxed = true) {
        every { getVariable<String>("orderId") } returns "ORDER-1"
        every { activityInstanceId } returns "serviceTask_bookCosts:42"
    }
    private val service = mockk<ExternalTaskService>(relaxed = true)

    @Test
    fun `books the cancellation costs with the operation of the task`() {
        // when
        underTest.execute(task, service)

        // then: the costs are booked under the operation of this activity instance, and the task completed
        verify { useCase.bookCosts(OrderId("ORDER-1"), OperationId.of(OrderId("ORDER-1"), "serviceTask_bookCosts:42")) }
        verify { service.complete(task, emptyMap()) }
    }
}
