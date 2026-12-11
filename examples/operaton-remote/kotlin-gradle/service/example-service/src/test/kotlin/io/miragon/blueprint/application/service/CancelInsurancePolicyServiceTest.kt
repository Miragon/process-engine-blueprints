package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.outbound.InsurancePort
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.testLeasingApplication
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.Runs
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import java.util.UUID

class CancelInsurancePolicyServiceTest {

    private val insurance = mockk<InsurancePort>()
    private val processedOperations = mockk<ProcessedOperationRepository>(relaxed = true)
    private val operationId = OperationId("operation-1")
    private val underTest = CancelInsurancePolicyService(insurance = insurance, processedOperations = processedOperations)

    @Test
    fun `cancelPolicy delegates the compensation to the insurer`() {

        // given: an application whose policy must be revoked
        val application = testLeasingApplication()
        every { insurance.cancelPolicy(application.id) } just Runs

        // when: the policy is cancelled
        underTest.cancelPolicy(application.id, operationId)

        // then: the insurance out-port revokes the policy
        verify { insurance.cancelPolicy(application.id) }
        verify { processedOperations.save(operationId) }
        confirmVerified(insurance)
    }

    @Test
    fun `cancelPolicy repeats no work for an operation that was carried out before`() {

        // given: an earlier delivery of the job already carried out the operation
        every { processedOperations.exists(operationId) } returns true

        // when: the job is delivered again
        underTest.cancelPolicy(ApplicationId(UUID.randomUUID()), operationId)

        // then: no port is called and the operation is not recorded again
        verify(exactly = 0) { processedOperations.save(any()) }
        confirmVerified(insurance)
    }
}
