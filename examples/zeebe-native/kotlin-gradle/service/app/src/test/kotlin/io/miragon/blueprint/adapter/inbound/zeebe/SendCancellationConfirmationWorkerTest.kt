package io.miragon.blueprint.adapter.inbound.zeebe

import io.camunda.client.api.response.ActivatedJob
import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.application.port.inbound.SendCancellationConfirmationUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import java.util.UUID

class SendCancellationConfirmationWorkerTest {

    private val useCase = mockk<SendCancellationConfirmationUseCase>(relaxed = true)
    private val operations = mockk<IdempotentOperationExecutor> {
        every { runOnce(any(), any()) } answers { secondArg<() -> Unit>().invoke() }
    }
    private val worker = SendCancellationConfirmationWorker(useCase, operations)
    private val job = mockk<ActivatedJob> {
        every { elementId } returns "serviceTask_sendCancellationConfirmation"
        every { elementInstanceKey } returns 42L
    }

    @Test
    fun `delegates to the use case once per operation of the job`() {
        // given
        val id = ApplicationId(UUID.randomUUID())

        // when
        worker.handle(job, id.value.toString())

        // then
        verify { operations.runOnce(OperationId.of(id, "serviceTask_sendCancellationConfirmation", 42L), any()) }
        verify { useCase.sendCancellationConfirmation(id) }
    }
}
