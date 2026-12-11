package io.miragon.blueprint.adapter.outbound.engine;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import io.miragon.blueprint.adapter.outbound.engine.LeasingProcessOutboxPublisher.EngineCommand;
import io.namastack.outbox.handler.OutboxProcessingGroup;
import io.namastack.outbox.handler.OutboxRecordMetadata;
import java.time.Instant;
import java.util.Map;
import org.cibseven.rest.client.ApiClient;
import org.cibseven.rest.client.api.MessageApi;
import org.cibseven.rest.client.api.ProcessInstanceApi;
import org.cibseven.rest.client.api.TaskApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

class LeasingProcessOutboxPublisherTest {

    private static final String APPLICATION_ID = "123e4567-e89b-12d3-a456-426614174000";

    private final OutboxRecordMetadata firstAttempt = metadata(0);
    private final OutboxRecordMetadata retry = metadata(1);

    private MockRestServiceServer server;
    private LeasingProcessOutboxPublisher underTest;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://engine/engine-rest");
        server = MockRestServiceServer.bindTo(builder).build();
        ApiClient client = new ApiClient(builder.build()).setBasePath("http://engine/engine-rest");
        underTest = new LeasingProcessOutboxPublisher(new MessageApi(client), new TaskApi(client), new ProcessInstanceApi(client));
    }

    @Test
    @DisplayName("starts the process via its message start event with typed variables")
    void startsTheProcessViaItsMessageStartEventWithTypedVariables() {
        // given: an engine that accepts the start message
        server.expect(requestTo("http://engine/engine-rest/message"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.messageName").value("miravelo.leasingRequestReceived"))
                .andExpect(jsonPath("$.businessKey").value(APPLICATION_ID))
                .andExpect(jsonPath("$.processVariables.applicationId.value").value(APPLICATION_ID))
                .andExpect(jsonPath("$.processVariables.monthlyNetIncome.type").value("Double"))
                .andExpect(jsonPath("$.processVariables.age.type").value("Integer"))
                .andRespond(withSuccess());

        // when
        underTest.send(startCommand(), firstAttempt);

        // then
        server.verify();
    }

    @Test
    @DisplayName("a repeated start finds the process of its business key and starts no second one")
    void aRepeatedStartFindsTheProcessOfItsBusinessKeyAndStartsNoSecondOne() {
        // given: the earlier attempt started the process
        server.expect(requestTo(containsString("/process-instance?")))
                .andExpect(queryParam("businessKey", APPLICATION_ID))
                .andRespond(withSuccess("[{\"id\":\"instance-1\"}]", MediaType.APPLICATION_JSON));

        // when
        underTest.send(startCommand(), retry);

        // then: no start message was sent
        server.verify();
    }

    @Test
    @DisplayName("correlates a message by business key")
    void correlatesAMessageByBusinessKey() {
        // given: an engine that accepts the correlation
        server.expect(requestTo("http://engine/engine-rest/message"))
                .andExpect(jsonPath("$.messageName").value("miravelo.contractSigned"))
                .andExpect(jsonPath("$.businessKey").value(APPLICATION_ID))
                .andRespond(withSuccess());

        // when
        underTest.send(new EngineCommand.CorrelateMessage(APPLICATION_ID, "miravelo.contractSigned"), firstAttempt);

        // then
        server.verify();
    }

    @Test
    @DisplayName("a message that does not correlate on the first attempt is an error")
    void aMessageThatDoesNotCorrelateOnTheFirstAttemptIsAnError() {
        // given: no token waits for the message
        server.expect(requestTo("http://engine/engine-rest/message")).andRespond(withBadRequest());

        // when / then: the outbox tries again
        assertThatThrownBy(() -> underTest.send(
                new EngineCommand.CorrelateMessage(APPLICATION_ID, "miravelo.contractSigned"), firstAttempt))
                .isInstanceOf(RestClientResponseException.class);
    }

    @Test
    @DisplayName("a message that no longer correlates on a retry was taken by the earlier attempt")
    void aMessageThatNoLongerCorrelatesOnARetryWasTakenByTheEarlierAttempt() {
        // given: the earlier attempt moved the token on
        server.expect(requestTo("http://engine/engine-rest/message")).andRespond(withBadRequest());

        // when / then
        assertThatCode(() -> underTest.send(
                new EngineCommand.CorrelateMessage(APPLICATION_ID, "miravelo.contractSigned"), retry))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("completes the user task by its id with typed variables")
    void completesTheUserTaskByItsIdWithTypedVariables() {
        // given
        server.expect(requestTo("http://engine/engine-rest/task/task-1/complete"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.variables.alternativeFound.value").value(true))
                .andExpect(jsonPath("$.variables.bikeId.value").value("BIKE-100"))
                .andRespond(withSuccess());

        // when
        underTest.send(new EngineCommand.CompleteUserTask(
                APPLICATION_ID, "task-1", Map.of("alternativeFound", true, "bikeId", "BIKE-100")), firstAttempt);

        // then
        server.verify();
    }

    @Test
    @DisplayName("a user task that is gone was completed before")
    void aUserTaskThatIsGoneWasCompletedBefore() {
        // given: the engine refuses the completion, and the task no longer exists
        server.expect(requestTo("http://engine/engine-rest/task/task-1/complete")).andRespond(withServerError());
        server.expect(requestTo("http://engine/engine-rest/task/task-1")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        // when / then
        assertThatCode(() -> underTest.send(new EngineCommand.CompleteUserTask(APPLICATION_ID, "task-1", Map.of()), retry))
                .doesNotThrowAnyException();
        server.verify();
    }

    @Test
    @DisplayName("a refused completion of a task that still exists is an error")
    void aRefusedCompletionOfATaskThatStillExistsIsAnError() {
        // given
        server.expect(requestTo("http://engine/engine-rest/task/task-1/complete")).andRespond(withServerError());
        server.expect(requestTo("http://engine/engine-rest/task/task-1"))
                .andRespond(withSuccess("{\"id\":\"task-1\"}", MediaType.APPLICATION_JSON));

        // when / then: the outbox tries again
        assertThatThrownBy(() -> underTest.send(new EngineCommand.CompleteUserTask(APPLICATION_ID, "task-1", Map.of()), retry))
                .isInstanceOf(RestClientResponseException.class);
    }

    private static EngineCommand.StartProcessByMessage startCommand() {
        return new EngineCommand.StartProcessByMessage(
                APPLICATION_ID,
                "miravelo.leasingRequestReceived",
                Map.of("applicationId", APPLICATION_ID, "monthlyNetIncome", 3500.0, "age", 35));
    }

    private static OutboxRecordMetadata metadata(int failureCount) {
        return new OutboxRecordMetadata(
                APPLICATION_ID, "cibseven-engine-command", Instant.now(), Map.of(), failureCount, null,
                OutboxProcessingGroup.DEFAULT);
    }
}
