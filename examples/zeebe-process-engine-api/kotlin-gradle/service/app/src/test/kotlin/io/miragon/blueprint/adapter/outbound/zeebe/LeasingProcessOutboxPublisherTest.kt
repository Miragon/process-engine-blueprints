package io.miragon.blueprint.adapter.outbound.zeebe

import dev.bpmcrafters.processengineapi.Empty
import dev.bpmcrafters.processengineapi.correlation.CorrelateMessageCmd
import dev.bpmcrafters.processengineapi.correlation.CorrelationApi
import dev.bpmcrafters.processengineapi.process.ProcessInformation
import dev.bpmcrafters.processengineapi.process.StartProcessApi
import dev.bpmcrafters.processengineapi.process.StartProcessByMessageCmd
import dev.bpmcrafters.processengineapi.task.CompleteTaskCmd
import dev.bpmcrafters.processengineapi.task.TaskInformation
import dev.bpmcrafters.processengineapi.task.UserTaskCompletionApi
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport
import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessOutboxPublisher.EngineCommand
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture

class LeasingProcessOutboxPublisherTest {

    private val startProcessApi = mockk<StartProcessApi>()
    private val correlationApi = mockk<CorrelationApi>()
    private val userTaskSupport = mockk<UserTaskSupport>()
    private val userTaskCompletionApi = mockk<UserTaskCompletionApi>()
    private val underTest = LeasingProcessOutboxPublisher(
        startProcessApi = startProcessApi,
        correlationApi = correlationApi,
        userTaskSupport = userTaskSupport,
        userTaskCompletionApi = userTaskCompletionApi,
    )

    private val applicationId = "123e4567-e89b-12d3-a456-426614174000"

    @Test
    fun `starts the process by message with the application variables`() {
        // given
        val cmd = slot<StartProcessByMessageCmd>()
        every { startProcessApi.startProcess(capture(cmd)) } returns
            CompletableFuture.completedFuture(mockk<ProcessInformation>())
        val variables = mapOf("applicationId" to applicationId, "age" to 35)

        // when
        underTest.send(EngineCommand.StartProcessByMessage(applicationId, "miravelo.leasingRequestReceived", variables))

        // then
        assertThat(cmd.captured.messageName).isEqualTo("miravelo.leasingRequestReceived")
        assertThat(cmd.captured.get()).isEqualTo(variables)
    }

    @Test
    fun `publishes a message with the application id as correlation key`() {
        // given
        val cmd = slot<CorrelateMessageCmd>()
        every { correlationApi.correlateMessage(capture(cmd)) } returns CompletableFuture.completedFuture(Empty)

        // when
        underTest.send(EngineCommand.CorrelateMessage(applicationId, "miravelo.contractSigned"))

        // then
        assertThat(cmd.captured.messageName).isEqualTo("miravelo.contractSigned")
        assertThat(cmd.captured.correlation.get().correlationKey).isEqualTo(applicationId)
        assertThat(cmd.captured.get()).isEmpty()
    }

    @Test
    fun `completes the user task by its id with its variables`() {
        // given
        val cmd = slot<CompleteTaskCmd>()
        every { userTaskCompletionApi.completeTask(capture(cmd)) } returns CompletableFuture.completedFuture(Empty)

        // when
        underTest.send(EngineCommand.CompleteUserTask(applicationId, "task-1", mapOf("alternativeFound" to true)))

        // then
        assertThat(cmd.captured.taskId).isEqualTo("task-1")
        assertThat(cmd.captured.get()).isEqualTo(mapOf("alternativeFound" to true))
    }

    @Test
    fun `a failed completion of a task that has left the pool was completed before`() {
        // given: the engine refuses the completion, and the user-task delivery no longer holds the task
        every { userTaskCompletionApi.completeTask(any()) } throws IllegalStateException("task not found")
        every { userTaskSupport.getAllTasks() } returns listOf(task("task-other"))

        // when / then
        assertThatCode { underTest.send(EngineCommand.CompleteUserTask(applicationId, "task-1", emptyMap())) }
            .doesNotThrowAnyException()
    }

    @Test
    fun `a failed completion of a task still in the pool is an error`() {
        // given: the engine refuses the completion of a task that is still open
        every { userTaskCompletionApi.completeTask(any()) } throws IllegalStateException("engine unavailable")
        every { userTaskSupport.getAllTasks() } returns listOf(task("task-1"))

        // when / then: the outbox tries again
        assertThatThrownBy { underTest.send(EngineCommand.CompleteUserTask(applicationId, "task-1", emptyMap())) }
            .hasMessage("engine unavailable")
    }

    private fun task(taskId: String) = TaskInformation(taskId = taskId, meta = emptyMap())
}
