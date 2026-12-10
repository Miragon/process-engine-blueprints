package io.miragon.blueprint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.bpmcrafters.processengineapi.Empty;
import dev.bpmcrafters.processengineapi.correlation.CorrelationApi;
import dev.bpmcrafters.processengineapi.task.TaskInformation;
import dev.bpmcrafters.processengineapi.task.UserTaskCompletionApi;
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport;
import io.camunda.client.CamundaClient;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
        CamundaClient camundaClient() {
            return mock(CamundaClient.class, RETURNS_DEEP_STUBS);
        }
    }

    @MockitoBean
    private CorrelationApi correlationApi;

    @MockitoBean
    private UserTaskSupport userTaskSupport;

    @MockitoBean
    private UserTaskCompletionApi userTaskCompletionApi;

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

    private final ApplicationId id = new ApplicationId(UUID.randomUUID());

    @Test
    void sendsACommandOnceItsTransactionHasCommitted() {
        // given
        when(correlationApi.correlateMessage(any())).thenReturn(CompletableFuture.completedFuture(Empty.INSTANCE));

        // when
        inTransaction(status -> process.correlateContractSigned(id));

        // then: the message reaches the engine, and the delivered record is deleted
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            verify(correlationApi).correlateMessage(
                    argThat(cmd -> id.value().toString().equals(cmd.getCorrelation().get().getCorrelationKey())));
            assertThat(recordsOf(id)).isZero();
        });
    }

    @Test
    void sendsNothingWhenTheTransactionRollsBack() {
        // when
        inTransaction(status -> {
            process.correlateContractSigned(id);
            status.setRollbackOnly();
        });

        // then: no record is left, and the engine hears nothing
        assertThat(recordsOf(id)).isZero();
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                verify(correlationApi, never()).correlateMessage(any()));
    }

    @Test
    void theEngineMovesOnOnlyAfterTheAlternativeBikeIsCommitted() {
        // given: an application whose clarification is open
        applications.save(application());
        when(userTaskSupport.getAllTasks())
                .thenReturn(List.of(new TaskInformation("task-7", Map.of("activityId", "userTask_clarifyAlternative"))));
        when(userTaskSupport.getPayload("task-7")).thenReturn(Map.of("applicationId", id.value().toString()));
        AtomicReference<Optional<Bike>> bikeSeenByEngine = new AtomicReference<>(Optional.empty());
        when(userTaskCompletionApi.completeTask(any())).thenAnswer(invocation -> {
            bikeSeenByEngine.set(readCommitted(() -> bikes.findByBikeId(new BikeId("BIKE-ALT-1"))));
            return CompletableFuture.completedFuture(Empty.INSTANCE);
        });

        // when: the clerk picks a new alternative bike
        selectAlternative.selectAlternative(
                new SelectAlternativeUseCase.Command(id, true, new BikeId("BIKE-ALT-1"), "City Cruiser"));

        // then: a worker the completion wakes up finds the bike
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(bikeSeenByEngine.get()).contains(new Bike(new BikeId("BIKE-ALT-1"), "City Cruiser")));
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
