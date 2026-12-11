package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.NotificationPort
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.miragon.blueprint.domain.leasing.testLeasingApplication
import io.miragon.blueprint.domain.operation.OperationId
import io.mockk.Runs
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.UUID

class SendCancellationConfirmationServiceTest {

    private val repository = mockk<LeasingApplicationRepository>()
    private val notification = mockk<NotificationPort>()
    private val processedOperations = mockk<ProcessedOperationRepository>(relaxed = true)
    private val operationId = OperationId("operation-1")
    private val underTest = SendCancellationConfirmationService(repository = repository, notification = notification, processedOperations = processedOperations)

    @Test
    fun `sendCancellationConfirmation confirms to the customer and marks the application cancelled`() {

        // given: an application in the repository
        val application = testLeasingApplication()
        every { repository.findById(application.id) } returns application
        every { notification.send(any(), application) } just Runs
        val saved = slot<io.miragon.blueprint.domain.leasing.LeasingApplication>()
        every { repository.save(capture(saved)) } answers { saved.captured }

        // when: the cancellation confirmation is sent
        underTest.sendCancellationConfirmation(application.id, operationId)

        // then: the customer is informed and the application is moved to CANCELLED
        verify { repository.findById(application.id) }
        verify { notification.send(any(), application) }
        verify { repository.save(any()) }
        assertThat(saved.captured.status).isEqualTo(LeasingStatus.CANCELLED)
        verify { processedOperations.save(operationId) }
        confirmVerified(repository, notification)
    }

    @Test
    fun `sendCancellationConfirmation fails for an unknown application`() {

        // given: an application id the repository does not know
        val unknownId = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174999"))
        every { repository.findById(unknownId) } returns null

        // when / then: the lookup fails, nobody is notified and nothing is persisted
        assertThatThrownBy { underTest.sendCancellationConfirmation(unknownId, operationId) }
            .isInstanceOf(ApplicationNotFoundException::class.java)
            .hasMessage("Unknown application $unknownId")
        verify { repository.findById(unknownId) }
        confirmVerified(repository, notification)
    }

    @Test
    fun `sendCancellationConfirmation repeats no work for an operation that was carried out before`() {

        // given: an earlier delivery of the job already carried out the operation
        every { processedOperations.exists(operationId) } returns true

        // when: the job is delivered again
        underTest.sendCancellationConfirmation(ApplicationId(UUID.randomUUID()), operationId)

        // then: no port is called and the operation is not recorded again
        verify(exactly = 0) { processedOperations.save(any()) }
        confirmVerified(repository, notification)
    }
}
