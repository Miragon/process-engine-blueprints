package io.miragon.blueprint.adapter.inbound.operaton

import io.miragon.blueprint.IdempotentOperationExecutor
import io.miragon.blueprint.application.port.inbound.SendContractUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.operaton.bpm.client.task.ExternalTask
import org.operaton.bpm.client.task.ExternalTaskService
import org.junit.jupiter.api.Test
import java.util.UUID

class SendContractWorkerTest {

    private val useCase = mockk<SendContractUseCase>(relaxed = true)
    private val operations = mockk<IdempotentOperationExecutor>()
    private val underTest = SendContractWorker(useCase, operations)

    private val applicationId = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
    private val task = mockk<ExternalTask>(relaxed = true) {
        every { businessKey } returns applicationId.value.toString()
        every { activityInstanceId } returns "serviceTask_sendContract:42"
    }
    private val service = mockk<ExternalTaskService>(relaxed = true)

    @Test
    fun `delegates to the use case once per operation of the task`() {
        // given: the executor runs the work of a new operation
        val work = slot<() -> Unit>()
        every { operations.runOnce(any(), capture(work)) } answers { work.captured() }

        // when
        underTest.execute(task, service)

        // then: the contract is sent under the operation of this activity instance, and the task completed
        verify { operations.runOnce(OperationId.of(applicationId, "serviceTask_sendContract:42"), any()) }
        verify { useCase.sendContract(applicationId) }
        verify { service.complete(task, emptyMap()) }
    }
}
