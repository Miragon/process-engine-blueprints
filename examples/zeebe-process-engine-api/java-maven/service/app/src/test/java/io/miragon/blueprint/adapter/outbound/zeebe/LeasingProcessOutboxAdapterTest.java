package io.miragon.blueprint.adapter.outbound.zeebe;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.bpmcrafters.processengineapi.task.TaskInformation;
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport;
import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessAdapter.EngineCommand;
import io.miragon.blueprint.adapter.process.Messages;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.namastack.outbox.Outbox;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LeasingProcessOutboxAdapterTest {

    private final Outbox outbox = mock(Outbox.class);
    private final UserTaskSupport userTaskSupport = mock(UserTaskSupport.class);
    private final LeasingProcessOutboxAdapter underTest = new LeasingProcessOutboxAdapter(outbox, userTaskSupport);

    private final ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));
    private final String applicationId = id.value().toString();

    @Test
    void submitRequest_schedules_the_start_of_the_process_with_the_application_variables() {
        // when
        underTest.submitRequest(testLeasingApplication().id(id).build());

        // then: the start carries the DMN inputs and the correlation variable, under the application id
        Map<String, Object> variables = Map.of(
                "applicationId", applicationId,
                "bikeId", "BIKE-900",
                "monthlyNetIncome", 3500.0,
                "age", 35);
        verify(outbox).schedule(
                new EngineCommand.StartProcessByMessage(
                        applicationId, Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.getValue(), variables),
                applicationId);
    }

    @Test
    void correlateContractSigned_schedules_the_message_under_the_application_id() {
        underTest.correlateContractSigned(id);

        verify(outbox).schedule(
                new EngineCommand.CorrelateMessage(applicationId, Messages.MIRAVELO_CONTRACT_SIGNED.getValue()), applicationId);
    }

    @Test
    void correlateHandoverReported_schedules_the_message_under_the_application_id() {
        underTest.correlateHandoverReported(id);

        verify(outbox).schedule(
                new EngineCommand.CorrelateMessage(applicationId, Messages.MIRAVELO_HANDOVER_REPORTED.getValue()), applicationId);
    }

    @Test
    void correlateApplicationWithdrawn_schedules_the_message_under_the_application_id() {
        underTest.correlateApplicationWithdrawn(id);

        verify(outbox).schedule(
                new EngineCommand.CorrelateMessage(applicationId, Messages.MIRAVELO_APPLICATION_WITHDRAWN.getValue()),
                applicationId);
    }

    @Test
    void completeAlternativeClarification_schedules_the_completion_of_the_task_it_resolves_by_application_id() {
        // given: an open task delivered to the user-task pool for this application
        when(userTaskSupport.getAllTasks()).thenReturn(List.of(task("task-1")));
        when(userTaskSupport.getPayload("task-1")).thenReturn(Map.of("applicationId", applicationId));

        // when: an alternative bike is selected from the outside
        underTest.completeAlternativeClarification(id, true, new BikeId("BIKE-42"));

        // then: the resolved task is to be completed with the decision and the chosen bike
        Map<String, Object> variables = Map.of("alternativeFound", true, "bikeId", "BIKE-42");
        verify(outbox).schedule(new EngineCommand.CompleteUserTask(applicationId, "task-1", variables), applicationId);
    }

    @Test
    void completeAlternativeClarification_skips_tasks_of_other_applications_and_unreadable_payloads() {
        // given: a stale task whose payload lookup fails and a task of another application, before the matching one
        when(userTaskSupport.getAllTasks()).thenReturn(List.of(task("task-stale"), task("task-other"), task("task-1")));
        when(userTaskSupport.getPayload("task-stale")).thenThrow(new IllegalArgumentException("unknown task"));
        when(userTaskSupport.getPayload("task-other")).thenReturn(Map.of("applicationId", UUID.randomUUID().toString()));
        when(userTaskSupport.getPayload("task-1")).thenReturn(Map.of("applicationId", applicationId));

        // when: the clarification ends without an alternative
        underTest.completeAlternativeClarification(id, false, null);

        // then: only the matching task is to be completed, with the decision only
        verify(outbox, times(1)).schedule(any(), anyString());
        verify(outbox).schedule(
                new EngineCommand.CompleteUserTask(applicationId, "task-1", Map.of("alternativeFound", false)), applicationId);
    }

    @Test
    void completeAlternativeClarification_waits_for_the_task_to_be_delivered() {
        // given: the task reaches the pool on the second look
        when(userTaskSupport.getAllTasks()).thenReturn(List.of()).thenReturn(List.of(task("task-1")));
        when(userTaskSupport.getPayload("task-1")).thenReturn(Map.of("applicationId", applicationId));

        // when
        underTest.completeAlternativeClarification(id, true, null);

        // then
        verify(outbox).schedule(
                new EngineCommand.CompleteUserTask(applicationId, "task-1", Map.of("alternativeFound", true)), applicationId);
        verify(userTaskSupport, times(2)).getAllTasks();
    }

    @Test
    void completeAlternativeClarification_fails_with_NoSuchElementException_when_no_task_appears() {
        // given: the token is not at the task, so the pool stays empty
        when(userTaskSupport.getAllTasks()).thenReturn(List.of());

        // when / then: the REST advice maps this to a 409, and nothing is scheduled
        assertThatThrownBy(() -> underTest.completeAlternativeClarification(id, true, null))
                .isInstanceOf(NoSuchElementException.class);
        verify(outbox, never()).schedule(any(), anyString());
    }

    @Test
    void completeAlternativeClarification_keeps_the_interrupt_and_fails_unchecked_when_the_wait_is_interrupted() {
        // given: no task in the pool yet and an interrupted caller
        when(userTaskSupport.getAllTasks()).thenReturn(List.of());
        Thread.currentThread().interrupt();
        try {
            // when / then: the wait aborts at once with an unchecked exception, which rolls back the use case
            assertThatThrownBy(() -> underTest.completeAlternativeClarification(id, true, null))
                    .isExactlyInstanceOf(IllegalStateException.class)
                    .hasCauseInstanceOf(InterruptedException.class);
            // and: the interrupt flag stays visible to the caller
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
        verify(userTaskSupport, times(1)).getAllTasks();
        verify(outbox, never()).schedule(any(), anyString());
    }

    @Test
    void completeReturnClarification_schedules_the_completion_of_the_clarify_return_task_without_variables() {
        // given: a stale clarify-alternative task and the open clarify-return task of this application in the pool
        when(userTaskSupport.getAllTasks())
                .thenReturn(List.of(task("task-1"), task("task-2", "userTask_clarifyReturn")));
        when(userTaskSupport.getPayload(any())).thenReturn(Map.of("applicationId", applicationId));

        // when: the back office confirms the return
        underTest.completeReturnClarification(id);

        // then: only the clarify-return task is to be completed, without variables
        verify(outbox, times(1)).schedule(any(), anyString());
        verify(outbox).schedule(new EngineCommand.CompleteUserTask(applicationId, "task-2", Map.of()), applicationId);
    }

    private static TaskInformation task(String taskId) {
        return task(taskId, "userTask_clarifyAlternative");
    }

    private static TaskInformation task(String taskId, String activityId) {
        return new TaskInformation(taskId, Map.of("activityId", activityId));
    }
}
