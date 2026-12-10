package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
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

class ReportHandoverServiceTest {

    private val process = mockk<LeasingProcess>()
    private val repository = mockk<LeasingApplicationRepository>()
    private val underTest = ReportHandoverService(process = process, repository = repository)

    @Test
    fun `reportHandover correlates the message and persists the HANDED_OVER status`() {

        // given: an ordered application
        val id = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
        val application = testLeasingApplication(id = id, status = LeasingStatus.ORDERED)
        every { repository.findById(id) } returns application
        every { process.correlateHandoverReported(id) } just Runs
        every { repository.save(any()) } answers { firstArg() }

        // when: the handover is reported
        underTest.reportHandover(id)

        // then: the message is correlated and the application is persisted with HANDED_OVER
        verify { repository.findById(id) }
        verify { process.correlateHandoverReported(id) }
        verify { repository.save(match { it.status == LeasingStatus.HANDED_OVER }) }
        confirmVerified(process, repository)
    }

    @Test
    fun `reportHandover does not persist when correlation fails`() {

        // given: a known application and a correlation that throws
        val id = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174001"))
        every { repository.findById(id) } returns testLeasingApplication(id = id, status = LeasingStatus.ORDERED)
        every { process.correlateHandoverReported(id) } throws RuntimeException("no token")

        // when / then: the exception propagates and nothing is persisted
        assertThatThrownBy { underTest.reportHandover(id) }
            .isInstanceOf(RuntimeException::class.java)
            .hasMessage("no token")
        verify { repository.findById(id) }
        verify { process.correlateHandoverReported(id) }
        verify(exactly = 0) { repository.save(any()) }
        confirmVerified(process, repository)
    }

    @Test
    fun `reportHandover fails for a bike that is not ordered without correlating`() {

        // given: an application whose bike has not been ordered yet
        val id = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174002"))
        every { repository.findById(id) } returns testLeasingApplication(id = id, status = LeasingStatus.RECEIVED)

        // when / then: the handover is refused, which the REST adapter maps to 409, before it reaches the engine
        assertThatThrownBy { underTest.reportHandover(id) }
            .isInstanceOf(TransitionNotAllowedException::class.java)
            .hasMessage("Application $id cannot move from RECEIVED to HANDED_OVER")
        verify { repository.findById(id) }
        confirmVerified(process, repository)
    }

    @Test
    fun `reportHandover fails for an unknown application without correlating`() {

        // given: no application is stored under the id
        val unknownId = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174999"))
        every { repository.findById(unknownId) } returns null

        // when / then: the lookup fails with an ApplicationNotFoundException, which the REST adapter maps to 404,
        // before the handover reaches the engine
        assertThatThrownBy { underTest.reportHandover(unknownId) }
            .isInstanceOf(ApplicationNotFoundException::class.java)
            .hasMessage("Unknown application $unknownId")
        verify { repository.findById(unknownId) }
        confirmVerified(process, repository)
    }
}
