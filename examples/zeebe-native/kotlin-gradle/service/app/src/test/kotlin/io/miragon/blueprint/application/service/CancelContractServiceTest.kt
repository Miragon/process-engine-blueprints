package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.outbound.ContractPort
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.leasing.ContractId
import io.miragon.blueprint.domain.leasing.ContractNotIssuedException
import io.miragon.blueprint.domain.leasing.testLeasingApplication
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.Runs
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.UUID

class CancelContractServiceTest {

    private val repository = mockk<LeasingApplicationRepository>()
    private val contract = mockk<ContractPort>()
    private val processedOperations = mockk<ProcessedOperationRepository>(relaxed = true)
    private val operationId = OperationId("operation-1")
    private val underTest = CancelContractService(repository = repository, contract = contract, processedOperations = processedOperations)

    @Test
    fun `cancelContract revokes the contract recorded on the application`() {

        // given: an application that already carries an issued contract
        val application = testLeasingApplication(contractId = ContractId("CONTRACT-1"))
        every { repository.findById(application.id) } returns application
        every { contract.revokeContract(any()) } just Runs

        // when: the contract is cancelled as part of the compensation
        underTest.cancelContract(application.id, operationId)

        // then: the recorded contract id is revoked in the contract system
        verify { repository.findById(application.id) }
        verify { contract.revokeContract(ContractId("CONTRACT-1")) }
        verify { processedOperations.save(operationId) }
        confirmVerified(repository, contract)
    }

    @Test
    fun `cancelContract fails when the application is unknown`() {

        // given: an id the repository cannot resolve
        val id = ApplicationId.of("123e4567-e89b-12d3-a456-426614174000")
        every { repository.findById(id) } returns null

        // when/then: cancellation fails and no contract is touched
        assertThatThrownBy { underTest.cancelContract(id, operationId) }
            .isInstanceOf(ApplicationNotFoundException::class.java)
        verify { repository.findById(id) }
        confirmVerified(repository, contract)
    }

    @Test
    fun `cancelContract fails when no contract was issued for the application`() {

        // given: an application that never received a contract
        val application = testLeasingApplication(contractId = null)
        every { repository.findById(application.id) } returns application

        // when/then: cancellation fails and no contract is touched
        assertThatThrownBy { underTest.cancelContract(application.id, operationId) }
            .isInstanceOf(ContractNotIssuedException::class.java)
        verify { repository.findById(application.id) }
        confirmVerified(repository, contract)
    }

    @Test
    fun `cancelContract repeats no work for an operation that was carried out before`() {

        // given: an earlier delivery of the job already carried out the operation
        every { processedOperations.exists(operationId) } returns true

        // when: the job is delivered again
        underTest.cancelContract(ApplicationId(UUID.randomUUID()), operationId)

        // then: no port is called and the operation is not recorded again
        verify(exactly = 0) { processedOperations.save(any()) }
        confirmVerified(repository, contract)
    }
}
