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
import io.mockk.verify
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
    fun `sendCancellationConfirmation loads the application, notifies the customer and persists the cancelled status`() {

        // given: an application in the repository
        val application = testLeasingApplication()
        every { repository.findById(application.id) } returns application
        every { notification.send(any(), application) } just Runs
        every { repository.save(any()) } answers { firstArg() }

        // when: the cancellation confirmation is sent
        underTest.sendCancellationConfirmation(application.id, operationId)

        // then: the application is loaded, the customer informed and the application saved as CANCELLED
        verify { repository.findById(application.id) }
        verify { notification.send(any(), application) }
        verify { repository.save(match { it.status == LeasingStatus.CANCELLED }) }
        verify { processedOperations.save(operationId) }
        confirmVerified(repository, notification)
    }

    @Test
    fun `sendCancellationConfirmation fails for an unknown application`() {

        // given: no application is stored under the id
        val id = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
        every { repository.findById(id) } returns null

        // when / then: the lookup fails with an ApplicationNotFoundException, which the REST adapter maps to 404
        assertThatThrownBy { underTest.sendCancellationConfirmation(id, operationId) }
            .isInstanceOf(ApplicationNotFoundException::class.java)
            .hasMessage("Unknown application $id")
        verify(exactly = 0) { repository.save(any()) }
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
