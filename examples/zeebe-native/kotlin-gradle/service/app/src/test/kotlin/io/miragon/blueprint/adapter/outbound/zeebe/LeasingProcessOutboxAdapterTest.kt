package io.miragon.blueprint.adapter.outbound.zeebe

import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessAdapter.EngineCommand
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.namastack.outbox.Outbox
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class LeasingProcessOutboxAdapterTest {

    private val engine = CamundaClientStub()
    private val outbox = mockk<Outbox>(relaxed = true)
    private val underTest = LeasingProcessOutboxAdapter(outbox, engine.client)

    private val applicationId = "123e4567-e89b-12d3-a456-426614174000"

    @Test
    fun `schedules the start of the process under the application id`() {
        // given
        val application = LeasingApplication(
            id = ApplicationId.of(applicationId),
            customerName = CustomerName("Test Customer"),
            email = Email("test@example.com"),
            age = 35,
            monthlyNetIncome = 3500.0,
            bikeId = BikeId("BIKE-1"),
            status = LeasingStatus.RECEIVED,
            createdAt = LocalDateTime.now(),
        )

        // when
        underTest.submitRequest(application)

        // then
        val variables = mapOf<String, Any>(
            "applicationId" to applicationId,
            "bikeId" to "BIKE-1",
            "monthlyNetIncome" to 3500.0,
            "age" to 35,
        )
        verify {
            outbox.schedule(
                EngineCommand.StartProcessByMessage(applicationId, "miravelo.leasingRequestReceived", variables),
                applicationId,
            )
        }
    }

    @Test
    fun `schedules a message under the application id`() {
        // when
        underTest.correlateContractSigned(ApplicationId.of(applicationId))

        // then
        verify {
            outbox.schedule(EngineCommand.PublishMessage(applicationId, "miravelo.contractSigned"), applicationId)
        }
    }

    @Test
    fun `schedules the completion of the open clarification and skips a task completed meanwhile`() {
        // given: the search lists a task completed meanwhile and the open task of the application
        engine.openTasks(engine.userTask(1L), engine.userTask(2L))
        engine.taskVariablesFail(1L, statusCode = 404)
        engine.taskVariables(2L, applicationId)

        // when: the clarification is completed with an alternative bike
        underTest.completeAlternativeClarification(ApplicationId.of(applicationId), true, BikeId("BIKE-901"))

        // then: the completion of the open task is scheduled with the decision
        val variables = mapOf<String, Any>("alternativeFound" to true, "bikeId" to "BIKE-901")
        verify { outbox.schedule(EngineCommand.CompleteUserTask(applicationId, 2L, variables), applicationId) }
    }

    @Test
    fun `fails in the request when no open clarification belongs to the application`() {
        // given: the only listed task was completed meanwhile
        engine.openTasks(engine.userTask(1L))
        engine.taskVariablesFail(1L, statusCode = 404)

        // when / then: the action is not available, and nothing is scheduled
        assertThatThrownBy {
            underTest.completeAlternativeClarification(ApplicationId.of(applicationId), false, null)
        }.isInstanceOf(NoSuchElementException::class.java)
        verify(exactly = 0) { outbox.schedule(any(), any<String>()) }
    }
}
