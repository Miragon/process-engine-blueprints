package io.miragon.blueprint.adapter.outbound.zeebe

import dev.bpmcrafters.processengineapi.task.TaskInformation
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport
import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessAdapter.EngineCommand
import io.miragon.blueprint.adapter.process.Messages
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.testLeasingApplication
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.namastack.outbox.Outbox
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.UUID

class LeasingProcessOutboxAdapterTest {

    private val outbox = mockk<Outbox>(relaxed = true)
    private val userTaskSupport = mockk<UserTaskSupport>()
    private val underTest = LeasingProcessOutboxAdapter(outbox, userTaskSupport)

    private val id = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
    private val applicationId = id.value.toString()

    @Test
    fun `submitRequest schedules the start of the process with the application variables`() {
        // when
        underTest.submitRequest(testLeasingApplication(id = id))

        // then: the start carries the DMN inputs and the correlation variable, under the application id
        val variables = mapOf(
            "applicationId" to applicationId,
            "bikeId" to "BIKE-900",
            "monthlyNetIncome" to 3500.0,
            "age" to 35,
        )
        verify {
            outbox.schedule(
                EngineCommand.StartProcessByMessage(applicationId, Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.value, variables),
                applicationId,
            )
        }
    }

    @Test
    fun `correlateContractSigned schedules the message under the application id`() {
        underTest.correlateContractSigned(id)

        verify { outbox.schedule(EngineCommand.CorrelateMessage(applicationId, Messages.MIRAVELO_CONTRACT_SIGNED.value), applicationId) }
    }

    @Test
    fun `correlateHandoverReported schedules the message under the application id`() {
        underTest.correlateHandoverReported(id)

        verify { outbox.schedule(EngineCommand.CorrelateMessage(applicationId, Messages.MIRAVELO_HANDOVER_REPORTED.value), applicationId) }
    }

    @Test
    fun `correlateApplicationWithdrawn schedules the message under the application id`() {
        underTest.correlateApplicationWithdrawn(id)

        verify { outbox.schedule(EngineCommand.CorrelateMessage(applicationId, Messages.MIRAVELO_APPLICATION_WITHDRAWN.value), applicationId) }
    }

    @Test
    fun `completeAlternativeClarification schedules the completion of the task it resolves by application id`() {
        // given: an open task delivered to the user-task pool for this application
        every { userTaskSupport.getAllTasks() } returns listOf(task("task-1"))
        every { userTaskSupport.getPayload("task-1") } returns mapOf("applicationId" to applicationId)

        // when: an alternative bike is selected from the outside
        underTest.completeAlternativeClarification(id, alternativeFound = true, bikeId = BikeId("BIKE-42"))

        // then: the resolved task is to be completed with the decision and the chosen bike
        val variables = mapOf("alternativeFound" to true, "bikeId" to "BIKE-42")
        verify { outbox.schedule(EngineCommand.CompleteUserTask(applicationId, "task-1", variables), applicationId) }
    }

    @Test
    fun `completeAlternativeClarification skips tasks of other applications and unreadable payloads`() {
        // given: a stale task whose payload lookup fails and a task of another application, before the matching one
        every { userTaskSupport.getAllTasks() } returns listOf(task("task-stale"), task("task-other"), task("task-1"))
        every { userTaskSupport.getPayload("task-stale") } throws IllegalArgumentException("unknown task")
        every { userTaskSupport.getPayload("task-other") } returns mapOf("applicationId" to UUID.randomUUID().toString())
        every { userTaskSupport.getPayload("task-1") } returns mapOf("applicationId" to applicationId)

        // when: the clarification ends without an alternative
        underTest.completeAlternativeClarification(id, alternativeFound = false, bikeId = null)

        // then: only the matching task is to be completed, with the decision only
        val variables = mapOf("alternativeFound" to false)
        verify(exactly = 1) { outbox.schedule(any(), any<String>()) }
        verify { outbox.schedule(EngineCommand.CompleteUserTask(applicationId, "task-1", variables), applicationId) }
    }

    @Test
    fun `completeAlternativeClarification waits for the task to be delivered`() {
        // given: the task reaches the pool on the second look
        every { userTaskSupport.getAllTasks() } returnsMany listOf(emptyList(), listOf(task("task-1")))
        every { userTaskSupport.getPayload("task-1") } returns mapOf("applicationId" to applicationId)

        // when
        underTest.completeAlternativeClarification(id, alternativeFound = true, bikeId = null)

        // then
        verify { outbox.schedule(EngineCommand.CompleteUserTask(applicationId, "task-1", mapOf("alternativeFound" to true)), applicationId) }
        verify(exactly = 2) { userTaskSupport.getAllTasks() }
    }

    @Test
    fun `completeAlternativeClarification fails with NoSuchElementException when no task appears`() {
        // given: the token is not at the task, so the pool stays empty
        every { userTaskSupport.getAllTasks() } returns emptyList()

        // when / then: the REST advice maps this to a 409, and nothing is scheduled
        assertThatThrownBy { underTest.completeAlternativeClarification(id, alternativeFound = true, bikeId = null) }
            .isInstanceOf(NoSuchElementException::class.java)
        verify(exactly = 0) { outbox.schedule(any(), any<String>()) }
    }

    @Test
    fun `completeAlternativeClarification keeps the interrupt and fails unchecked when the wait is interrupted`() {
        // given: no task in the pool yet and an interrupted caller
        every { userTaskSupport.getAllTasks() } returns emptyList()
        Thread.currentThread().interrupt()
        try {
            // when / then: the wait aborts at once with an unchecked exception, which rolls back the use case
            assertThatThrownBy { underTest.completeAlternativeClarification(id, alternativeFound = true, bikeId = null) }
                .isExactlyInstanceOf(IllegalStateException::class.java)
                .hasCauseInstanceOf(InterruptedException::class.java)
            // and: the interrupt flag stays visible to the caller
            assertThat(Thread.currentThread().isInterrupted).isTrue()
        } finally {
            Thread.interrupted()
        }
        verify(exactly = 1) { userTaskSupport.getAllTasks() }
        verify(exactly = 0) { outbox.schedule(any(), any<String>()) }
    }

    @Test
    fun `completeReturnClarification schedules the completion of the clarify-return task without variables`() {
        // given: a stale clarify-alternative task and the open clarify-return task of this application in the pool
        every { userTaskSupport.getAllTasks() } returns
            listOf(task("task-1"), task("task-2", activityId = "userTask_clarifyReturn"))
        every { userTaskSupport.getPayload(any()) } returns mapOf("applicationId" to applicationId)

        // when: the back office confirms the return
        underTest.completeReturnClarification(id)

        // then: only the clarify-return task is to be completed, without variables
        verify(exactly = 1) { outbox.schedule(any(), any<String>()) }
        verify { outbox.schedule(EngineCommand.CompleteUserTask(applicationId, "task-2", emptyMap()), applicationId) }
    }

    private fun task(taskId: String, activityId: String = "userTask_clarifyAlternative") =
        TaskInformation(taskId = taskId, meta = mapOf("activityId" to activityId))
}
