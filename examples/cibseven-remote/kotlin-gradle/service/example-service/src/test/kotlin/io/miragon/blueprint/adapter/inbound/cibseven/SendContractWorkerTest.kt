package io.miragon.blueprint.adapter.inbound.cibseven

import io.miragon.blueprint.application.port.inbound.SendContractUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.cibseven.bpm.client.task.ExternalTask
import org.cibseven.bpm.client.task.ExternalTaskService
import org.junit.jupiter.api.Test
import java.util.UUID

class SendContractWorkerTest {

    private val useCase = mockk<SendContractUseCase>(relaxed = true)
    private val underTest = SendContractWorker(useCase)

    private val applicationId = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
    private val task = mockk<ExternalTask>(relaxed = true) {
        every { businessKey } returns applicationId.value.toString()
        every { activityInstanceId } returns "serviceTask_sendContract:42"
    }
    private val service = mockk<ExternalTaskService>(relaxed = true)

    @Test
    fun `delegates to the use case with the operation of the task`() {
        // when
        underTest.execute(task, service)

        // then: the contract is sent under the operation of this activity instance, and the task completed
        verify { useCase.sendContract(applicationId, OperationId.of(applicationId, "serviceTask_sendContract:42")) }
        verify { service.complete(task, emptyMap()) }
    }
}
