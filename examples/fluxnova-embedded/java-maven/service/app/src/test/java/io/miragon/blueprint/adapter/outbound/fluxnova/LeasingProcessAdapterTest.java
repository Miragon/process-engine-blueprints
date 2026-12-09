package io.miragon.blueprint.adapter.outbound.fluxnova;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi;
import io.miragon.blueprint.adapter.process.Messages;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.finos.fluxnova.bpm.engine.MismatchingMessageCorrelationException;
import org.finos.fluxnova.bpm.engine.RuntimeService;
import org.finos.fluxnova.bpm.engine.TaskService;
import org.finos.fluxnova.bpm.engine.runtime.MessageCorrelationBuilder;
import org.finos.fluxnova.bpm.engine.task.Task;
import org.finos.fluxnova.bpm.engine.task.TaskQuery;
import org.junit.jupiter.api.Test;

class LeasingProcessAdapterTest {

    private final RuntimeService runtimeService = mock(RuntimeService.class);
    private final TaskService taskService = mock(TaskService.class);
    private final LeasingProcessAdapter underTest = new LeasingProcessAdapter(runtimeService, taskService);

    private final ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));

    @Test
    void submitRequestStartsTheProcessByMessageWithTheApplicationVariables() {

        // given: a leasing application and a stubbed runtime service
        LeasingApplication application = testLeasingApplication().id(id).build();

        // when: the request is submitted
        underTest.submitRequest(application);

        // then: the leasing-request message starts the process, keyed by the application id, with the DMN inputs and bike
        verify(runtimeService).startProcessInstanceByMessage(
                eq(Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.getValue()),
                eq(id.value().toString()),
                argThat(vars -> vars.get("age").equals(35)
                        && vars.get("monthlyNetIncome").equals(3500.0)
                        && vars.get("bikeId").equals("BIKE-900")));
        verifyNoMoreInteractions(runtimeService);
    }

    @Test
    void completeAlternativeClarificationCompletesTheUserTaskWithTheDecisionAndChosenBike() {

        // given: an open alternative-clarification task for the instance keyed by the application id
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("task-1");
        TaskQuery query = mock(TaskQuery.class);
        when(taskService.createTaskQuery()).thenReturn(query);
        when(query.processInstanceBusinessKey(any())).thenReturn(query);
        when(query.taskDefinitionKey(any())).thenReturn(query);
        when(query.singleResult()).thenReturn(task);

        // when: an alternative bike is selected from the outside
        underTest.completeAlternativeClarification(id, true, new BikeId("BIKE-42"));

        // then: the clarify-alternative task is located by business key and completed with the decision variables
        verify(taskService).createTaskQuery();
        verify(query).processInstanceBusinessKey(id.value().toString());
        verify(query).taskDefinitionKey(FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID);
        verify(taskService).complete(
                eq("task-1"),
                argThat(vars -> Boolean.TRUE.equals(vars.get("alternativeFound"))
                        && "BIKE-42".equals(vars.get("bikeId"))));
        verifyNoMoreInteractions(taskService);
    }

    @Test
    void completeReturnClarificationCompletesTheClarifyReturnTaskOfTheInstance() {

        // given: an open return-clarification task for the instance keyed by the application id
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("task-2");
        TaskQuery query = mock(TaskQuery.class);
        when(taskService.createTaskQuery()).thenReturn(query);
        when(query.processInstanceBusinessKey(any())).thenReturn(query);
        when(query.taskDefinitionKey(any())).thenReturn(query);
        when(query.singleResult()).thenReturn(task);

        // when: the back office confirms the return
        underTest.completeReturnClarification(id);

        // then: the clarify-return task is located by business key and completed without variables
        verify(taskService).createTaskQuery();
        verify(query).processInstanceBusinessKey(id.value().toString());
        verify(query).taskDefinitionKey(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID);
        verify(taskService).complete("task-2", Map.of());
        verifyNoMoreInteractions(taskService);
    }

    @Test
    void correlateContractSignedCorrelatesTheMessageByBusinessKey() {
        assertCorrelation(Messages.MIRAVELO_CONTRACT_SIGNED.getValue(), () -> underTest.correlateContractSigned(id));
    }

    @Test
    void correlateHandoverReportedCorrelatesTheMessageByBusinessKey() {
        assertCorrelation(Messages.MIRAVELO_HANDOVER_REPORTED.getValue(), () -> underTest.correlateHandoverReported(id));
    }

    @Test
    void correlateApplicationWithdrawnCorrelatesTheMessageByBusinessKey() {
        assertCorrelation(
                Messages.MIRAVELO_APPLICATION_WITHDRAWN.getValue(),
                () -> underTest.correlateApplicationWithdrawn(id));
    }

    @Test
    void aCorrelationTheProcessNoLongerWaitsForIsReportedAsNoSuchElementException() {

        // given: no instance with the application's business key waits for the message any more
        MessageCorrelationBuilder builder = mock(MessageCorrelationBuilder.class);
        when(runtimeService.createMessageCorrelation(any())).thenReturn(builder);
        when(builder.processInstanceBusinessKey(any())).thenReturn(builder);
        doThrow(new MismatchingMessageCorrelationException(
                Messages.MIRAVELO_HANDOVER_REPORTED.getValue(), "No matching token")).when(builder).correlate();

        // when / then: the engine's exception is translated, so no engine type leaves the adapter
        assertThatThrownBy(() -> underTest.correlateHandoverReported(id))
                .isInstanceOf(NoSuchElementException.class)
                .hasCauseInstanceOf(MismatchingMessageCorrelationException.class);
    }

    private void assertCorrelation(String expectedMessage, Runnable action) {

        // given: a message-correlation builder chain
        MessageCorrelationBuilder builder = mock(MessageCorrelationBuilder.class);
        when(runtimeService.createMessageCorrelation(any())).thenReturn(builder);
        when(builder.processInstanceBusinessKey(any())).thenReturn(builder);

        // when: the correlation is triggered
        action.run();

        // then: the expected message is correlated to the instance carrying the application's business key
        verify(runtimeService).createMessageCorrelation(expectedMessage);
        verify(builder).processInstanceBusinessKey(id.value().toString());
        verify(builder).correlate();
        verifyNoMoreInteractions(runtimeService, builder);
    }
}
