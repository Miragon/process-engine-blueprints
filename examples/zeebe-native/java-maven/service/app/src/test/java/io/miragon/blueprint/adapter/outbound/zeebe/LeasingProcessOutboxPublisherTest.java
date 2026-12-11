package io.miragon.blueprint.adapter.outbound.zeebe;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.camunda.client.api.CamundaFuture;
import io.camunda.client.api.ProblemDetail;
import io.camunda.client.api.command.ClientStatusException;
import io.camunda.client.api.command.CompleteUserTaskCommandStep1;
import io.camunda.client.api.command.ProblemException;
import io.camunda.client.api.command.PublishMessageCommandStep1;
import io.camunda.client.api.command.PublishMessageCommandStep1.PublishMessageCommandStep2;
import io.camunda.client.api.command.PublishMessageCommandStep1.PublishMessageCommandStep3;
import io.camunda.client.api.response.CompleteUserTaskResponse;
import io.camunda.client.api.response.PublishMessageResponse;
import io.grpc.Status;
import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessOutboxPublisher.EngineCommand;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LeasingProcessOutboxPublisherTest {

    private final CamundaClientStub engine = new CamundaClientStub();
    private final LeasingProcessOutboxPublisher underTest = new LeasingProcessOutboxPublisher(engine.client);

    private final String applicationId = "123e4567-e89b-12d3-a456-426614174000";

    @Test
    void publishes_a_message_with_an_id_made_of_the_application_and_the_message_name() {
        // given
        PublishMessageCommandStep2 correlation = mock(PublishMessageCommandStep2.class);
        PublishMessageCommandStep3 publish = publishCommand(engine.completedFuture(mock(PublishMessageResponse.class)), correlation);

        // when
        underTest.send(new EngineCommand.PublishMessage(applicationId, "miravelo.contractSigned"));

        // then
        verify(correlation).correlationKey(applicationId);
        verify(publish).messageId(applicationId + "-miravelo.contractSigned");
        verify(publish).timeToLive(Duration.ofSeconds(10));
        verify(publish).send();
    }

    @Test
    void starts_the_process_with_the_variables_of_the_start_message() {
        // given
        PublishMessageCommandStep3 publish = publishCommand(engine.completedFuture(mock(PublishMessageResponse.class)));
        Map<String, Object> variables = Map.of("applicationId", applicationId, "age", 35);

        // when
        underTest.send(new EngineCommand.StartProcessByMessage(applicationId, "miravelo.leasingRequestReceived", variables));

        // then
        verify(publish).messageId(applicationId + "-miravelo.leasingRequestReceived");
        verify(publish).variables(variables);
    }

    @Test
    void takes_a_message_Zeebe_already_holds_as_delivered() {
        // given
        publishCommand(failedFuture(new ClientStatusException(Status.ALREADY_EXISTS, null)));

        // when / then
        assertThatCode(() -> underTest.send(new EngineCommand.PublishMessage(applicationId, "miravelo.contractSigned")))
                .doesNotThrowAnyException();
    }

    @Test
    void throws_any_other_rejection_of_a_message_so_the_outbox_tries_again() {
        // given
        publishCommand(failedFuture(new ClientStatusException(Status.UNAVAILABLE, null)));

        // when / then
        assertThatThrownBy(() -> underTest.send(new EngineCommand.PublishMessage(applicationId, "miravelo.contractSigned")))
                .isInstanceOf(ClientStatusException.class);
    }

    @Test
    void completes_the_user_task_by_its_key_with_the_decision() {
        // given
        CompleteUserTaskCommandStep1 complete = completeCommand(42L, engine.completedFuture(mock(CompleteUserTaskResponse.class)));
        Map<String, Object> variables = Map.of("alternativeFound", true, "bikeId", "BIKE-901");

        // when
        underTest.send(new EngineCommand.CompleteUserTask(applicationId, 42L, variables));

        // then
        verify(complete).variables(variables);
        verify(complete).send();
    }

    @Test
    void takes_a_user_task_that_is_gone_as_completed() {
        // given
        completeCommand(42L, failedFuture(new ProblemException(404, "not found", new ProblemDetail())));

        // when / then
        assertThatCode(() -> underTest.send(new EngineCommand.CompleteUserTask(applicationId, 42L, Map.of())))
                .doesNotThrowAnyException();
    }

    @Test
    void throws_any_other_rejection_of_a_completion_so_the_outbox_tries_again() {
        // given
        completeCommand(42L, failedFuture(new ProblemException(503, "unavailable", new ProblemDetail())));

        // when / then
        assertThatThrownBy(() -> underTest.send(new EngineCommand.CompleteUserTask(applicationId, 42L, Map.of())))
                .isInstanceOf(ProblemException.class);
    }

    private PublishMessageCommandStep3 publishCommand(CamundaFuture<PublishMessageResponse> result) {
        return publishCommand(result, mock(PublishMessageCommandStep2.class));
    }

    private PublishMessageCommandStep3 publishCommand(
            CamundaFuture<PublishMessageResponse> result, PublishMessageCommandStep2 correlation) {
        PublishMessageCommandStep1 name = mock(PublishMessageCommandStep1.class);
        PublishMessageCommandStep3 publish = mock(PublishMessageCommandStep3.class);
        when(engine.client.newPublishMessageCommand()).thenReturn(name);
        when(name.messageName(anyString())).thenReturn(correlation);
        when(correlation.correlationKey(anyString())).thenReturn(publish);
        when(publish.messageId(anyString())).thenReturn(publish);
        when(publish.variables(anyMap())).thenReturn(publish);
        when(publish.timeToLive(any())).thenReturn(publish);
        when(publish.send()).thenReturn(result);
        return publish;
    }

    private CompleteUserTaskCommandStep1 completeCommand(long userTaskKey, CamundaFuture<CompleteUserTaskResponse> result) {
        CompleteUserTaskCommandStep1 complete = mock(CompleteUserTaskCommandStep1.class);
        when(engine.client.newCompleteUserTaskCommand(userTaskKey)).thenReturn(complete);
        when(complete.variables(anyMap())).thenReturn(complete);
        when(complete.send()).thenReturn(result);
        return complete;
    }

    @SuppressWarnings("unchecked")
    private <T> CamundaFuture<T> failedFuture(RuntimeException exception) {
        CamundaFuture<T> future = mock(CamundaFuture.class);
        when(future.join()).thenThrow(exception);
        return future;
    }
}
