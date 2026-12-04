package io.miragon.blueprint.adapter.outbound.zeebe

import io.camunda.client.api.command.CompleteUserTaskCommandStep1
import io.camunda.client.api.response.CompleteUserTaskResponse
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.common.zeebe.engine.ProcessEngineApi
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class LeasingProcessAdapterTest {

    private val engine = CamundaClientStub()
    private val underTest = LeasingProcessAdapter(mockk<ProcessEngineApi>(), engine.client)

    private val applicationId = "123e4567-e89b-12d3-a456-426614174000"

    @Test
    fun `completes the clarification of the application and skips a task completed meanwhile`() {
        // given: the search lists a task completed meanwhile and the open task of the application
        engine.openTasks(engine.userTask(1L), engine.userTask(2L))
        engine.taskVariablesFail(1L, statusCode = 404)
        engine.taskVariables(2L, applicationId)
        val completeCommand = mockk<CompleteUserTaskCommandStep1>()
        every { engine.client.newCompleteUserTaskCommand(2L) } returns completeCommand
        every { completeCommand.variables(any<Map<String, Any>>()) } returns completeCommand
        every { completeCommand.send() } returns engine.completedFuture(mockk<CompleteUserTaskResponse>())

        // when: the clarification is completed with an alternative bike
        underTest.completeAlternativeClarification(ApplicationId.of(applicationId), true, BikeId("BIKE-901"))

        // then: the open task of the application is completed with the decision
        verify { completeCommand.variables(mapOf<String, Any>("alternativeFound" to true, "bikeId" to "BIKE-901")) }
        verify { completeCommand.send() }
    }

    @Test
    fun `fails when no open clarification belongs to the application`() {
        // given: the only listed task was completed meanwhile
        engine.openTasks(engine.userTask(1L))
        engine.taskVariablesFail(1L, statusCode = 404)

        // when / then: the action is not available
        assertThatThrownBy {
            underTest.completeAlternativeClarification(ApplicationId.of(applicationId), false, null)
        }.isInstanceOf(NoSuchElementException::class.java)
    }
}
