package io.miragon.blueprint;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.application.port.inbound.SelectAlternativeUseCase;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.LeasingStatus;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.cibseven.rest.client.api.MessageApi;
import org.cibseven.rest.client.api.ProcessInstanceApi;
import org.cibseven.rest.client.api.TaskApi;
import org.cibseven.rest.client.model.TaskWithAttachmentAndCommentDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The outbox end to end on H2, with a mocked engine client: what a use case tells the engine leaves its transaction
 * only when the transaction commits. It lives in the root package because it drives a use case and watches the
 * engine adapter, which no single layer may do.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class TransactionalOutboxTest {

    @MockitoBean
    private MessageApi messageApi;

    @MockitoBean
    private TaskApi taskApi;

    @MockitoBean
    private ProcessInstanceApi processInstanceApi;

    @Autowired
    private LeasingProcess process;

    @Autowired
    private SelectAlternativeUseCase selectAlternative;

    @Autowired
    private LeasingApplicationRepository applications;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private final ApplicationId id = new ApplicationId(UUID.randomUUID());

    @Test
    @DisplayName("sends a command once its transaction has committed")
    void sendsACommandOnceItsTransactionHasCommitted() {
        // when
        inTransaction(status -> process.correlateContractSigned(id));

        // then: the message reaches the engine, and the delivered record is deleted
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            verify(messageApi).deliverMessageWithHttpInfo(argThat(message -> id.value().toString().equals(message.getBusinessKey())));
            assertThat(recordsOf(id)).isZero();
        });
    }

    @Test
    @DisplayName("sends nothing when the transaction rolls back")
    void sendsNothingWhenTheTransactionRollsBack() {
        // when
        inTransaction(status -> {
            process.correlateContractSigned(id);
            status.setRollbackOnly();
        });

        // then: no record is left, and the engine hears nothing
        assertThat(recordsOf(id)).isZero();
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                verify(messageApi, never()).deliverMessageWithHttpInfo(
                        argThat(message -> id.value().toString().equals(message.getBusinessKey()))));
    }

    @Test
    @DisplayName("an unknown alternative bike sends nothing to the engine")
    void anUnknownAlternativeBikeSendsNothingToTheEngine() {
        // given: an application whose clarification is open
        applications.save(testLeasingApplication().id(id).status(LeasingStatus.ORDERED).build());
        when(taskApi.getTasks(any(TaskApi.GetTasksRequest.class)))
                .thenReturn(List.of(new TaskWithAttachmentAndCommentDto().id("task-7")));

        // when: the clerk picks a bike the catalogue does not know
        assertThatThrownBy(() -> selectAlternative.selectAlternative(
                new SelectAlternativeUseCase.Command(id, true, new BikeId("BIKE-UNKNOWN"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown bike BIKE-UNKNOWN");

        // then: no record is left, and the task stays open
        assertThat(recordsOf(id)).isZero();
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                verify(taskApi, never()).completeWithHttpInfo(eq("task-7"), any()));
    }

    private void inTransaction(Consumer<TransactionStatus> work) {
        new TransactionTemplate(transactionManager).executeWithoutResult(work);
    }

    private Integer recordsOf(ApplicationId id) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_record WHERE record_key = ?", Integer.class, id.value().toString());
    }
}
