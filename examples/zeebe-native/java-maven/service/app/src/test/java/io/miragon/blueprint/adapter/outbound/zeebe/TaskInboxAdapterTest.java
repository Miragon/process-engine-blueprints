package io.miragon.blueprint.adapter.outbound.zeebe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.camunda.client.api.command.ProblemException;
import io.miragon.blueprint.application.port.outbound.TaskInboxPort;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class TaskInboxAdapterTest {

    private final CamundaClientStub engine = new CamundaClientStub();
    private final TaskInboxAdapter underTest = new TaskInboxAdapter(engine.client);

    private final String applicationId = "123e4567-e89b-12d3-a456-426614174000";

    @Test
    void translates_open_tasks_into_their_application_id_and_creation_date() {
        // given: one open task whose scope carries the application id
        engine.openTasks(engine.userTask(1L, OffsetDateTime.of(2026, 6, 23, 9, 0, 0, 0, ZoneOffset.UTC)));
        engine.taskVariables(1L, applicationId);

        // when: the inbox is read
        List<TaskInboxPort.OpenClarification> result = underTest.findOpenClarifications();

        // then: the task surfaces as its case, never as an engine task id
        assertThat(result).containsExactly(new TaskInboxPort.OpenClarification(
                ApplicationId.of(applicationId),
                LocalDateTime.of(2026, 6, 23, 9, 0)));
    }

    @Test
    void skips_a_task_completed_while_the_inbox_is_read() {
        // given: the search still lists a task whose variables are already gone
        engine.openTasks(engine.userTask(1L), engine.userTask(2L));
        engine.taskVariablesFail(1L, 404);
        engine.taskVariables(2L, applicationId);

        // when: the inbox is read
        List<TaskInboxPort.OpenClarification> result = underTest.findOpenClarifications();

        // then: the completed task is skipped, the open one is listed
        assertThat(result).extracting(TaskInboxPort.OpenClarification::applicationId)
                .containsExactly(ApplicationId.of(applicationId));
    }

    @Test
    void passes_on_an_engine_error_other_than_a_missing_task() {
        // given: the engine fails while the task's variables are read
        engine.openTasks(engine.userTask(1L));
        engine.taskVariablesFail(1L, 500);

        // when / then: the error is not mistaken for a completed task
        assertThatThrownBy(underTest::findOpenClarifications).isInstanceOf(ProblemException.class);
    }
}
