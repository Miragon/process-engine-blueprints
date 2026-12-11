package io.miragon.blueprint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.camunda.client.CamundaClient;
import io.camunda.client.api.CamundaFuture;
import io.camunda.client.api.command.CompleteUserTaskCommandStep1;
import io.camunda.client.api.command.PublishMessageCommandStep1;
import io.camunda.client.api.command.PublishMessageCommandStep1.PublishMessageCommandStep2;
import io.camunda.client.api.command.PublishMessageCommandStep1.PublishMessageCommandStep3;
import io.camunda.client.api.response.CompleteUserTaskResponse;
import io.camunda.client.api.response.PublishMessageResponse;
import io.miragon.blueprint.adapter.outbound.zeebe.CamundaClientStub;
import io.miragon.blueprint.application.port.inbound.SelectAlternativeUseCase;
import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.bike.Bike;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.CustomerName;
import io.miragon.blueprint.domain.leasing.Email;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.leasing.LeasingStatus;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The outbox end to end on H2, with a mocked engine: what a use case tells the engine leaves its transaction only
 * when the transaction commits. It lives in the root package because it drives a use case and watches the engine
 * adapter, which no single layer may do.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.autoconfigure.exclude=io.camunda.client.spring.configuration.CamundaAutoConfiguration")
@ActiveProfiles("test")
class TransactionalOutboxTest {

    @TestConfiguration
    static class MockEngineConfiguration {

        @Bean
        CamundaClientStub camundaClientStub() {
            return new CamundaClientStub();
        }

        @Bean
        CamundaClient camundaClient(CamundaClientStub stub) {
            return stub.client;
        }
    }

    @Autowired
    private CamundaClientStub engine;

    @Autowired
    private LeasingProcess process;

    @Autowired
    private SelectAlternativeUseCase selectAlternative;

    @Autowired
    private LeasingApplicationRepository applications;

    @Autowired
    private BikePortfolioRepository bikes;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private final ApplicationId id = ApplicationId.newId();

    @BeforeEach
    void resetEngine() {
        reset(engine.client);
    }

    @Test
    void sends_a_command_once_its_transaction_has_committed() {
        // given
        PublishMessageCommandStep3 publish = publishCommand();

        // when
        inTransaction(status -> process.correlateContractSigned(id));

        // then: the message reaches the engine, and the delivered record is deleted
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            verify(publish).messageId(id.value() + "-miravelo.contractSigned");
            assertThat(recordsOf(id)).isZero();
        });
    }

    @Test
    void sends_nothing_when_the_transaction_rolls_back() {
        // when
        inTransaction(status -> {
            process.correlateContractSigned(id);
            status.setRollbackOnly();
        });

        // then: no record is left, and the engine hears nothing
        assertThat(recordsOf(id)).isZero();
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(2))
                .untilAsserted(() -> verify(engine.client, never()).newPublishMessageCommand());
    }

    @Test
    void the_engine_moves_on_only_after_the_alternative_bike_is_committed() {
        // given: an application whose clarification is open
        applications.save(application());
        engine.openTasks(engine.userTask(7L));
        engine.taskVariables(7L, id.value().toString());
        AtomicReference<Optional<Bike>> bikeSeenByEngine = new AtomicReference<>(Optional.empty());
        CompleteUserTaskCommandStep1 complete = mock(CompleteUserTaskCommandStep1.class);
        CamundaFuture<CompleteUserTaskResponse> completed = engine.completedFuture(mock(CompleteUserTaskResponse.class));
        when(engine.client.newCompleteUserTaskCommand(7L)).thenReturn(complete);
        when(complete.variables(anyMap())).thenReturn(complete);
        when(complete.send()).thenAnswer(invocation -> {
            bikeSeenByEngine.set(readCommitted(() -> bikes.findByBikeId(new BikeId("BIKE-ALT-1"))));
            return completed;
        });

        // when: the clerk picks a new alternative bike
        selectAlternative.selectAlternative(
                new SelectAlternativeUseCase.Command(id, true, new BikeId("BIKE-ALT-1"), "City Cruiser"));

        // then: a worker the completion wakes up finds the bike
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(bikeSeenByEngine.get()).contains(new Bike(new BikeId("BIKE-ALT-1"), "City Cruiser")));
    }

    private PublishMessageCommandStep3 publishCommand() {
        PublishMessageCommandStep1 name = mock(PublishMessageCommandStep1.class);
        PublishMessageCommandStep2 correlation = mock(PublishMessageCommandStep2.class);
        PublishMessageCommandStep3 publish = mock(PublishMessageCommandStep3.class);
        CamundaFuture<PublishMessageResponse> published = engine.completedFuture(mock(PublishMessageResponse.class));
        when(engine.client.newPublishMessageCommand()).thenReturn(name);
        when(name.messageName(anyString())).thenReturn(correlation);
        when(correlation.correlationKey(anyString())).thenReturn(publish);
        when(publish.messageId(anyString())).thenReturn(publish);
        when(publish.variables(anyMap())).thenReturn(publish);
        when(publish.timeToLive(any())).thenReturn(publish);
        when(publish.send()).thenReturn(published);
        return publish;
    }

    private void inTransaction(Consumer<TransactionStatus> work) {
        new TransactionTemplate(transactionManager).executeWithoutResult(work);
    }

    private <T> T readCommitted(Supplier<T> read) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> read.get());
    }

    private Integer recordsOf(ApplicationId id) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_record WHERE record_key = ?", Integer.class, id.value().toString());
    }

    private LeasingApplication application() {
        return new LeasingApplication(
                id,
                new CustomerName("Test Customer"),
                new Email("test@example.com"),
                35,
                3500.0,
                new BikeId("BIKE-OOS"),
                LeasingStatus.ORDERED,
                LocalDateTime.now(),
                null,
                null);
    }
}
