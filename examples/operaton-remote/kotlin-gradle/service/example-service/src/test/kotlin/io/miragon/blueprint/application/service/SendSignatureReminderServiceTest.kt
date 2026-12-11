package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.NotificationPort
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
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

class SendSignatureReminderServiceTest {

    private val repository = mockk<LeasingApplicationRepository>()
    private val notification = mockk<NotificationPort>()
    private val processedOperations = mockk<ProcessedOperationRepository>(relaxed = true)
    private val operationId = OperationId("operation-1")
    private val underTest = SendSignatureReminderService(repository = repository, notification = notification, processedOperations = processedOperations)

    @Test
    fun `sendSignatureReminder loads the application and reminds the customer`() {

        // given: an application in the repository
        val application = testLeasingApplication()
        every { repository.findById(application.id) } returns application
        every { notification.send(any(), application) } just Runs

        // when: the signature reminder is sent
        underTest.sendSignatureReminder(application.id, operationId)

        // then: the application is loaded and the customer is reminded
        verify { repository.findById(application.id) }
        verify { notification.send(any(), application) }
        verify { processedOperations.save(operationId) }
        confirmVerified(repository, notification)
    }

    @Test
    fun `sendSignatureReminder fails for an unknown application`() {

        // given: an application id the repository does not know
        val unknownId = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174999"))
        every { repository.findById(unknownId) } returns null

        // when / then: the lookup fails and nobody is reminded
        assertThatThrownBy { underTest.sendSignatureReminder(unknownId, operationId) }
            .isInstanceOf(ApplicationNotFoundException::class.java)
            .hasMessage("Unknown application $unknownId")
        verify { repository.findById(unknownId) }
        confirmVerified(repository, notification)
    }

    @Test
    fun `sendSignatureReminder repeats no work for an operation that was carried out before`() {

        // given: an earlier delivery of the job already carried out the operation
        every { processedOperations.exists(operationId) } returns true

        // when: the job is delivered again
        underTest.sendSignatureReminder(ApplicationId(UUID.randomUUID()), operationId)

        // then: no port is called and the operation is not recorded again
        verify(exactly = 0) { processedOperations.save(any()) }
        confirmVerified(repository, notification)
    }
}
