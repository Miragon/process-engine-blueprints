package io.miragon.blueprint.adapter.outbound.zeebe

import io.camunda.client.api.command.ProblemException
import io.miragon.blueprint.application.port.outbound.TaskInboxPort
import io.miragon.blueprint.domain.leasing.ApplicationId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

class TaskInboxAdapterTest {

    private val engine = CamundaClientStub()
    private val underTest = TaskInboxAdapter(engine.client)

    private val applicationId = "123e4567-e89b-12d3-a456-426614174000"

    @Test
    fun `translates open tasks into their application id and creation date`() {
        // given: one open task whose scope carries the application id
        engine.openTasks(engine.userTask(1L, OffsetDateTime.of(2026, 6, 23, 9, 0, 0, 0, ZoneOffset.UTC)))
        engine.taskVariables(1L, applicationId)

        // when: the inbox is read
        val result = underTest.findOpenClarifications()

        // then: the task surfaces as its case, never as an engine task id
        assertThat(result).containsExactly(
            TaskInboxPort.OpenClarification(
                applicationId = ApplicationId.of(applicationId),
                waitingSince = LocalDateTime.of(2026, 6, 23, 9, 0),
            ),
        )
    }

    @Test
    fun `skips a task completed while the inbox is read`() {
        // given: the search still lists a task whose variables are already gone
        engine.openTasks(engine.userTask(1L), engine.userTask(2L))
        engine.taskVariablesFail(1L, statusCode = 404)
        engine.taskVariables(2L, applicationId)

        // when: the inbox is read
        val result = underTest.findOpenClarifications()

        // then: the completed task is skipped, the open one is listed
        assertThat(result.map { it.applicationId }).containsExactly(ApplicationId.of(applicationId))
    }

    @Test
    fun `passes on an engine error other than a missing task`() {
        // given: the engine fails while the task's variables are read
        engine.openTasks(engine.userTask(1L))
        engine.taskVariablesFail(1L, statusCode = 500)

        // when / then: the error is not mistaken for a completed task
        assertThatThrownBy { underTest.findOpenClarifications() }.isInstanceOf(ProblemException::class.java)
    }
}
