package io.miragon.blueprint.adapter.inbound.zeebe

import io.camunda.client.api.response.ActivatedJob
import io.miragon.blueprint.application.port.inbound.IssueInsurancePolicyUseCase
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import java.util.UUID

class IssueInsurancePolicyWorkerTest {

    private val useCase = mockk<IssueInsurancePolicyUseCase>(relaxed = true)
    private val worker = IssueInsurancePolicyWorker(useCase)
    private val job = mockk<ActivatedJob> {
        every { elementId } returns "serviceTask_issueInsurancePolicy"
        every { elementInstanceKey } returns 42L
    }

    @Test
    fun `delegates to the use case with the operation of the job`() {
        // given
        val id = ApplicationId(UUID.randomUUID())

        // when
        worker.handle(job, id.value.toString())

        // then
        verify { useCase.issuePolicy(id, OperationId.of(id, "serviceTask_issueInsurancePolicy", 42L)) }
    }
}
