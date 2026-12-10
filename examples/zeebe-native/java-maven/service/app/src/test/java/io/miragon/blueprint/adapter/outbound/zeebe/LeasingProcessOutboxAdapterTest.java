package io.miragon.blueprint.adapter.outbound.zeebe;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessAdapter.EngineCommand;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.CustomerName;
import io.miragon.blueprint.domain.leasing.Email;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.leasing.LeasingStatus;
import io.namastack.outbox.Outbox;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;

class LeasingProcessOutboxAdapterTest {

    private final CamundaClientStub engine = new CamundaClientStub();
    private final Outbox outbox = mock(Outbox.class);
    private final LeasingProcessOutboxAdapter underTest = new LeasingProcessOutboxAdapter(outbox, engine.client);

    private final String applicationId = "123e4567-e89b-12d3-a456-426614174000";

    @Test
    void schedules_the_start_of_the_process_under_the_application_id() {
        // given
        LeasingApplication application = new LeasingApplication(
                ApplicationId.of(applicationId),
                new CustomerName("Test Customer"),
                new Email("test@example.com"),
                35,
                3500.0,
                new BikeId("BIKE-1"),
                LeasingStatus.RECEIVED,
                LocalDateTime.now(),
                null,
                null);

        // when
        underTest.submitRequest(application);

        // then
        Map<String, Object> variables = Map.of(
                "applicationId", applicationId,
                "bikeId", "BIKE-1",
                "monthlyNetIncome", 3500.0,
                "age", 35);
        verify(outbox).schedule(
                new EngineCommand.StartProcessByMessage(applicationId, "miravelo.leasingRequestReceived", variables),
                applicationId);
    }

    @Test
    void schedules_a_message_under_the_application_id() {
        // when
        underTest.correlateContractSigned(ApplicationId.of(applicationId));

        // then
        verify(outbox).schedule(new EngineCommand.PublishMessage(applicationId, "miravelo.contractSigned"), applicationId);
    }

    @Test
    void schedules_the_completion_of_the_open_clarification_and_skips_a_task_completed_meanwhile() {
        // given: the search lists a task completed meanwhile and the open task of the application
        engine.openTasks(engine.userTask(1L), engine.userTask(2L));
        engine.taskVariablesFail(1L, 404);
        engine.taskVariables(2L, applicationId);

        // when: the clarification is completed with an alternative bike
        underTest.completeAlternativeClarification(ApplicationId.of(applicationId), true, new BikeId("BIKE-901"));

        // then: the completion of the open task is scheduled with the decision
        Map<String, Object> variables = Map.of("alternativeFound", true, "bikeId", "BIKE-901");
        verify(outbox).schedule(new EngineCommand.CompleteUserTask(applicationId, 2L, variables), applicationId);
    }

    @Test
    void fails_in_the_request_when_no_open_clarification_belongs_to_the_application() {
        // given: the only listed task was completed meanwhile
        engine.openTasks(engine.userTask(1L));
        engine.taskVariablesFail(1L, 404);

        // when / then: the action is not available, and nothing is scheduled
        assertThatThrownBy(() -> underTest.completeAlternativeClarification(ApplicationId.of(applicationId), false, null))
                .isInstanceOf(NoSuchElementException.class);
        verify(outbox, never()).schedule(any(), anyString());
    }
}
