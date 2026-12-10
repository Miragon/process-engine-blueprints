package io.miragon.blueprint.adapter.inbound.operaton

import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.operaton.bpm.client.task.ExternalTask
import org.operaton.bpm.client.task.ExternalTaskService
import org.junit.jupiter.api.Test

class BookCostsWorkerTest {

    private val useCase = mockk<BookCancellationCostsUseCase>(relaxed = true)
    private val operations = mockk<IdempotentOperationExecutor>()
    private val underTest = BookCostsWorker(useCase, operations)

    private val task = mockk<ExternalTask>(relaxed = true) {
        every { getVariable<String>("orderId") } returns "ORDER-1"
        every { activityInstanceId } returns "serviceTask_bookCosts:42"
    }
    private val service = mockk<ExternalTaskService>(relaxed = true)

    @Test
    fun `books the cancellation costs once per operation of the task`() {
        // given: the executor runs the work of a new operation
        val work = slot<() -> Unit>()
        every { operations.runOnce(any(), capture(work)) } answers { work.captured() }

        // when
        underTest.execute(task, service)

        // then: the costs are booked under the operation of this activity instance, and the task completed
        verify { operations.runOnce(OperationId.of(OrderId("ORDER-1"), "serviceTask_bookCosts:42"), any()) }
        verify { useCase.bookCosts(OrderId("ORDER-1")) }
        verify { service.complete(task, emptyMap()) }
    }
}
