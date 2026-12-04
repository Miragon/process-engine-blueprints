package io.miragon.blueprint.adapter.outbound.zeebe;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.camunda.client.api.CamundaFuture;
import io.camunda.client.api.command.CompleteUserTaskCommandStep1;
import io.camunda.client.api.response.CompleteUserTaskResponse;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.common.zeebe.engine.ProcessEngineApi;
import java.util.Map;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;

class LeasingProcessAdapterTest {

    private final CamundaClientStub engine = new CamundaClientStub();
    private final LeasingProcessAdapter underTest = new LeasingProcessAdapter(mock(ProcessEngineApi.class), engine.client);

    private final String applicationId = "123e4567-e89b-12d3-a456-426614174000";

    @Test
    void completes_the_clarification_of_the_application_and_skips_a_task_completed_meanwhile() {
        // given: the search lists a task completed meanwhile and the open task of the application
        engine.openTasks(engine.userTask(1L), engine.userTask(2L));
        engine.taskVariablesFail(1L, 404);
        engine.taskVariables(2L, applicationId);
        CompleteUserTaskCommandStep1 completeCommand = mock(CompleteUserTaskCommandStep1.class);
        when(engine.client.newCompleteUserTaskCommand(2L)).thenReturn(completeCommand);
        when(completeCommand.variables(anyMap())).thenReturn(completeCommand);
        CamundaFuture<CompleteUserTaskResponse> completed = engine.completedFuture(mock(CompleteUserTaskResponse.class));
        when(completeCommand.send()).thenReturn(completed);

        // when: the clarification is completed with an alternative bike
        underTest.completeAlternativeClarification(ApplicationId.of(applicationId), true, new BikeId("BIKE-901"));

        // then: the open task of the application is completed with the decision
        verify(completeCommand).variables(Map.<String, Object>of("alternativeFound", true, "bikeId", "BIKE-901"));
        verify(completeCommand).send();
    }

    @Test
    void fails_when_no_open_clarification_belongs_to_the_application() {
        // given: the only listed task was completed meanwhile
        engine.openTasks(engine.userTask(1L));
        engine.taskVariablesFail(1L, 404);

        // when / then: the action is not available
        assertThatThrownBy(() -> underTest.completeAlternativeClarification(ApplicationId.of(applicationId), false, null))
                .isInstanceOf(NoSuchElementException.class);
    }
}
