package io.miragon.blueprint.adapter.outbound.zeebe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.bpmcrafters.processengineapi.Empty;
import dev.bpmcrafters.processengineapi.correlation.CorrelateMessageCmd;
import dev.bpmcrafters.processengineapi.correlation.CorrelationApi;
import dev.bpmcrafters.processengineapi.process.ProcessInformation;
import dev.bpmcrafters.processengineapi.process.StartProcessApi;
import dev.bpmcrafters.processengineapi.process.StartProcessByMessageCmd;
import dev.bpmcrafters.processengineapi.task.CompleteTaskCmd;
import dev.bpmcrafters.processengineapi.task.TaskInformation;
import dev.bpmcrafters.processengineapi.task.UserTaskCompletionApi;
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport;
import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessOutboxPublisher.EngineCommand;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class LeasingProcessOutboxPublisherTest {

    private static final String APPLICATION_ID = "123e4567-e89b-12d3-a456-426614174000";

    private final StartProcessApi startProcessApi = mock(StartProcessApi.class);
    private final CorrelationApi correlationApi = mock(CorrelationApi.class);
    private final UserTaskSupport userTaskSupport = mock(UserTaskSupport.class);
    private final UserTaskCompletionApi userTaskCompletionApi = mock(UserTaskCompletionApi.class);
    private final LeasingProcessOutboxPublisher underTest = new LeasingProcessOutboxPublisher(
            startProcessApi,
            correlationApi,
            userTaskSupport,
            userTaskCompletionApi);

    @Test
    void starts_the_process_by_message_with_the_application_variables() {
        // given
        when(startProcessApi.startProcess(any()))
                .thenReturn(CompletableFuture.completedFuture(mock(ProcessInformation.class)));
        Map<String, Object> variables = Map.of("applicationId", APPLICATION_ID, "age", 35);

        // when
        underTest.send(new EngineCommand.StartProcessByMessage(APPLICATION_ID, "miravelo.leasingRequestReceived", variables));

        // then
        ArgumentCaptor<StartProcessByMessageCmd> cmd = ArgumentCaptor.forClass(StartProcessByMessageCmd.class);
        verify(startProcessApi).startProcess(cmd.capture());
        assertThat(cmd.getValue().getMessageName()).isEqualTo("miravelo.leasingRequestReceived");
        assertThat(cmd.getValue().get()).isEqualTo(variables);
    }

    @Test
    void publishes_a_message_with_the_application_id_as_correlation_key() {
        // given
        when(correlationApi.correlateMessage(any())).thenReturn(CompletableFuture.completedFuture(Empty.INSTANCE));

        // when
        underTest.send(new EngineCommand.CorrelateMessage(APPLICATION_ID, "miravelo.contractSigned"));

        // then
        ArgumentCaptor<CorrelateMessageCmd> cmd = ArgumentCaptor.forClass(CorrelateMessageCmd.class);
        verify(correlationApi).correlateMessage(cmd.capture());
        assertThat(cmd.getValue().getMessageName()).isEqualTo("miravelo.contractSigned");
        assertThat(cmd.getValue().getCorrelation().get().getCorrelationKey()).isEqualTo(APPLICATION_ID);
        assertThat(cmd.getValue().get()).isEmpty();
    }

    @Test
    void completes_the_user_task_by_its_id_with_its_variables() {
        // given
        when(userTaskCompletionApi.completeTask(any())).thenReturn(CompletableFuture.completedFuture(Empty.INSTANCE));

        // when
        underTest.send(new EngineCommand.CompleteUserTask(APPLICATION_ID, "task-1", Map.of("alternativeFound", true)));

        // then
        ArgumentCaptor<CompleteTaskCmd> cmd = ArgumentCaptor.forClass(CompleteTaskCmd.class);
        verify(userTaskCompletionApi).completeTask(cmd.capture());
        assertThat(cmd.getValue().getTaskId()).isEqualTo("task-1");
        assertThat(cmd.getValue().get()).isEqualTo(Map.of("alternativeFound", true));
    }

    @Test
    void a_failed_completion_of_a_task_that_has_left_the_pool_was_completed_before() {
        // given: the engine refuses the completion, and the user-task delivery no longer holds the task
        when(userTaskCompletionApi.completeTask(any())).thenThrow(new IllegalStateException("task not found"));
        when(userTaskSupport.getAllTasks()).thenReturn(List.of(task("task-other")));

        // when / then
        assertThatCode(() -> underTest.send(new EngineCommand.CompleteUserTask(APPLICATION_ID, "task-1", Map.of())))
                .doesNotThrowAnyException();
    }

    @Test
    void a_failed_completion_of_a_task_still_in_the_pool_is_an_error() {
        // given: the engine refuses the completion of a task that is still open
        when(userTaskCompletionApi.completeTask(any())).thenThrow(new IllegalStateException("engine unavailable"));
        when(userTaskSupport.getAllTasks()).thenReturn(List.of(task("task-1")));

        // when / then: the outbox tries again
        assertThatThrownBy(() -> underTest.send(new EngineCommand.CompleteUserTask(APPLICATION_ID, "task-1", Map.of())))
                .hasMessage("engine unavailable");
    }

    private static TaskInformation task(String taskId) {
        return new TaskInformation(taskId, Map.of());
    }
}
