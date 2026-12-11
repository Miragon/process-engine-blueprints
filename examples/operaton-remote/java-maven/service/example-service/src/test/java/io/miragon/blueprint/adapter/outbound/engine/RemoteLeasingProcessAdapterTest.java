package io.miragon.blueprint.adapter.outbound.engine;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import io.miragon.blueprint.adapter.outbound.engine.LeasingProcessOutboxPublisher.EngineCommand;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.namastack.outbox.Outbox;
import java.util.Map;
import java.util.NoSuchElementException;
import org.operaton.rest.client.ApiClient;
import org.operaton.rest.client.api.TaskApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class RemoteLeasingProcessAdapterTest {

    private final Outbox outbox = mock(Outbox.class);
    private final LeasingApplication application = testLeasingApplication().build();
    private final String applicationId = application.id().value().toString();

    private MockRestServiceServer server;
    private RemoteLeasingProcessAdapter underTest;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://engine/engine-rest");
        server = MockRestServiceServer.bindTo(builder).build();
        ApiClient client = new ApiClient(builder.build()).setBasePath("http://engine/engine-rest");
        underTest = new RemoteLeasingProcessAdapter(outbox, new TaskApi(client));
    }

    @Test
    @DisplayName("schedules the start of the process under the application id")
    void schedulesTheStartOfTheProcessUnderTheApplicationId() {
        // when
        underTest.submitRequest(application);

        // then
        Map<String, Object> variables = Map.of(
                "applicationId", applicationId,
                "bikeId", application.bikeId().value(),
                "monthlyNetIncome", application.monthlyNetIncome(),
                "age", application.age());
        verify(outbox).schedule(
                new EngineCommand.StartProcessByMessage(applicationId, "miravelo.leasingRequestReceived", variables),
                applicationId);
    }

    @Test
    @DisplayName("schedules a message under the application id")
    void schedulesAMessageUnderTheApplicationId() {
        // when
        underTest.correlateApplicationWithdrawn(application.id());

        // then
        verify(outbox).schedule(
                new EngineCommand.CorrelateMessage(applicationId, "miravelo.applicationWithdrawn"), applicationId);
    }

    @Test
    @DisplayName("schedules the completion of the task it looks up by business key")
    void schedulesTheCompletionOfTheTaskItLooksUpByBusinessKey() {
        // given: one active clarify-alternative task for the application
        server.expect(requestTo("http://engine/engine-rest/task"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.processInstanceBusinessKey").value(applicationId))
                .andExpect(jsonPath("$.taskDefinitionKey").value("userTask_clarifyAlternative"))
                .andRespond(withSuccess("[{\"id\":\"task-1\"}]", MediaType.APPLICATION_JSON));

        // when
        underTest.completeAlternativeClarification(application.id(), true, new BikeId("BIKE-100"));

        // then
        Map<String, Object> variables = Map.of("alternativeFound", true, "bikeId", "BIKE-100");
        verify(outbox).schedule(new EngineCommand.CompleteUserTask(applicationId, "task-1", variables), applicationId);
        server.verify();
    }

    @Test
    @DisplayName("fails in the request when no active task exists")
    void failsInTheRequestWhenNoActiveTaskExists() {
        // given: the engine reports no active task
        server.expect(requestTo("http://engine/engine-rest/task")).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        // when / then: the action is not available, and nothing is scheduled
        assertThatThrownBy(() -> underTest.completeReturnClarification(application.id()))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("No active task");
        verify(outbox, never()).schedule(any(), anyString());
    }
}
