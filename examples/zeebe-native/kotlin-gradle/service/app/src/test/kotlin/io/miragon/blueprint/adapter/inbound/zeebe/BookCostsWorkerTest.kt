package io.miragon.blueprint.adapter.inbound.zeebe

import io.camunda.client.api.response.ActivatedJob
import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

class BookCostsWorkerTest {

    private val useCase = mockk<BookCancellationCostsUseCase>(relaxed = true)
    private val operations = mockk<IdempotentOperationExecutor> {
        every { runOnce(any(), any()) } answers { secondArg<() -> Unit>().invoke() }
    }
    private val worker = BookCostsWorker(useCase, operations)
    private val job = mockk<ActivatedJob> {
        every { elementId } returns "serviceTask_bookCosts"
        every { elementInstanceKey } returns 42L
    }

    @Test
    fun `books the cancellation costs once per operation of the job`() {
        // given
        val id = OrderId("ORDER-1")

        // when
        worker.handle(job, id.value)

        // then
        verify { operations.runOnce(OperationId.of(id, "serviceTask_bookCosts", 42L), any()) }
        verify { useCase.bookCosts(id) }
    }
}
