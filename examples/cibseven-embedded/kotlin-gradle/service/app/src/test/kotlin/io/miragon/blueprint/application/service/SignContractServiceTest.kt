package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.leasing.ContractId
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.miragon.blueprint.domain.leasing.TransitionNotAllowedException
import io.miragon.blueprint.domain.leasing.testLeasingApplication
import io.mockk.Runs
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.UUID

class SignContractServiceTest {

    private val process = mockk<LeasingProcess>()
    private val repository = mockk<LeasingApplicationRepository>()
    private val underTest = SignContractService(process = process, repository = repository)

    @Test
    fun `signContract correlates the contract-signed message`() {

        // given: a known application whose contract was issued
        val id = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
        every { repository.findById(id) } returns testLeasingApplication(id = id, contractId = ContractId("CONTRACT-1"))
        every { process.correlateContractSigned(id) } just Runs

        // when: the contract is signed
        underTest.signContract(id)

        // then: the contract-signed message is correlated for that application
        verify { repository.findById(id) }
        verify { process.correlateContractSigned(id) }
        confirmVerified(process, repository)
    }

    @Test
    fun `signContract refuses a status without a contract to sign without correlating`() {

        // given: an application whose bike is already ordered
        val id = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
        every { repository.findById(id) } returns
            testLeasingApplication(id = id, status = LeasingStatus.ORDERED, contractId = ContractId("CONTRACT-1"))

        // when / then: signing fails with a TransitionNotAllowedException, which the REST adapter maps to 409
        assertThatThrownBy { underTest.signContract(id) }
            .isInstanceOf(TransitionNotAllowedException::class.java)
        verify { repository.findById(id) }
        confirmVerified(process, repository)
    }

    @Test
    fun `signContract fails for an unknown application without correlating`() {

        // given: no application is stored under the id
        val unknownId = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174999"))
        every { repository.findById(unknownId) } returns null

        // when / then: the lookup fails with an ApplicationNotFoundException, which the REST adapter maps to 404
        assertThatThrownBy { underTest.signContract(unknownId) }
            .isInstanceOf(ApplicationNotFoundException::class.java)
            .hasMessage("Unknown application $unknownId")
        verify { repository.findById(unknownId) }
        confirmVerified(process, repository)
    }
}
