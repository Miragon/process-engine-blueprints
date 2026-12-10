package io.miragon.blueprint.adapter.inbound.zeebe

import io.camunda.client.api.response.ActivatedJob
import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.application.port.inbound.CancelContractUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import java.util.UUID

class CancelContractWorkerTest {

    private val useCase = mockk<CancelContractUseCase>(relaxed = true)
    private val operations = mockk<IdempotentOperationExecutor> {
        every { runOnce(any(), any()) } answers { secondArg<() -> Unit>().invoke() }
    }
    private val worker = CancelContractWorker(useCase, operations)
    private val job = mockk<ActivatedJob> {
        every { elementId } returns "serviceTask_cancelContract"
        every { elementInstanceKey } returns 42L
    }

    @Test
    fun `delegates to the use case once per operation of the job`() {
        // given
        val id = ApplicationId(UUID.randomUUID())

        // when
        worker.handle(job, id.value.toString())

        // then
        verify { operations.runOnce(OperationId.of(id, "serviceTask_cancelContract", 42L), any()) }
        verify { useCase.cancelContract(id) }
    }
}
