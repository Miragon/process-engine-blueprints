package io.miragon.blueprint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class IdempotentOperationExecutorTest {

    private final Set<OperationId> recorded = new HashSet<>();

    private final ProcessedOperationRepository processedOperations = new ProcessedOperationRepository() {
        @Override
        public boolean exists(OperationId operationId) {
            return recorded.contains(operationId);
        }

        @Override
        public void save(OperationId operationId) {
            recorded.add(operationId);
        }
    };

    private final IdempotentOperationExecutor underTest = new IdempotentOperationExecutor(processedOperations);

    private final ApplicationId applicationId =
            new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));

    private final AtomicInteger runs = new AtomicInteger();

    @Test
    @DisplayName("runs the work of a new operation and records it")
    void runsTheWorkOfANewOperationAndRecordsIt() {
        // given
        OperationId operationId = OperationId.of(applicationId, "serviceTask_sendContract:1");

        // when
        underTest.runOnce(operationId, runs::incrementAndGet);

        // then
        assertThat(runs).hasValue(1);
        assertThat(recorded).containsExactly(operationId);
    }

    @Test
    @DisplayName("skips the work when the external task is delivered again")
    void skipsTheWorkWhenTheExternalTaskIsDeliveredAgain() {
        // given: the external task ran once already
        OperationId operationId = OperationId.of(applicationId, "serviceTask_sendContract:1");
        underTest.runOnce(operationId, runs::incrementAndGet);

        // when: the same external task is delivered again
        underTest.runOnce(operationId, runs::incrementAndGet);

        // then: the work ran only once
        assertThat(runs).hasValue(1);
    }

    @Test
    @DisplayName("runs the work again for a new activity instance")
    void runsTheWorkAgainForANewActivityInstance() {
        // given: the first reminder was sent
        underTest.runOnce(OperationId.of(applicationId, "serviceTask_sendReminderMail:1"), runs::incrementAndGet);

        // when: the timer fires again and creates a new element instance
        underTest.runOnce(OperationId.of(applicationId, "serviceTask_sendReminderMail:2"), runs::incrementAndGet);

        // then: both reminders ran
        assertThat(runs).hasValue(2);
    }

    @Test
    @DisplayName("does not record an operation whose work failed")
    void doesNotRecordAnOperationWhoseWorkFailed() {
        // given
        OperationId operationId = OperationId.of(applicationId, "serviceTask_sendContract:1");

        // when: the work fails
        assertThatThrownBy(() -> underTest.runOnce(operationId, () -> {
            throw new IllegalStateException("Contract system is down");
        })).hasMessage("Contract system is down");

        // then: the operation is not recorded, so the retry runs the work
        assertThat(recorded).isEmpty();
    }
}
