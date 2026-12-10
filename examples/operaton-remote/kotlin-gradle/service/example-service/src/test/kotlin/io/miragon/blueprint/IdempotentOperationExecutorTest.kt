package io.miragon.blueprint

import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.UUID

class IdempotentOperationExecutorTest {

    private val recorded = mutableSetOf<OperationId>()
    private val processedOperations = object : ProcessedOperationRepository {
        override fun exists(operationId: OperationId) = operationId in recorded
        override fun save(operationId: OperationId) {
            recorded += operationId
        }
    }
    private val underTest = IdempotentOperationExecutor(processedOperations)

    private val applicationId = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
    private var runs = 0

    @Test
    fun `runs the work of a new operation and records it`() {
        // given
        val operationId = OperationId.of(applicationId, "serviceTask_sendContract:1")

        // when
        underTest.runOnce(operationId) { runs++ }

        // then
        assertThat(runs).isEqualTo(1)
        assertThat(recorded).containsExactly(operationId)
    }

    @Test
    fun `skips the work when the external task is delivered again`() {
        // given: the external task ran once already
        val operationId = OperationId.of(applicationId, "serviceTask_sendContract:1")
        underTest.runOnce(operationId) { runs++ }

        // when: the same external task is delivered again
        underTest.runOnce(operationId) { runs++ }

        // then: the work ran only once
        assertThat(runs).isEqualTo(1)
    }

    @Test
    fun `runs the work again for a new activity instance`() {
        // given: the first reminder was sent
        underTest.runOnce(OperationId.of(applicationId, "serviceTask_sendReminderMail:1")) { runs++ }

        // when: the timer fires again and creates a new element instance
        underTest.runOnce(OperationId.of(applicationId, "serviceTask_sendReminderMail:2")) { runs++ }

        // then: both reminders ran
        assertThat(runs).isEqualTo(2)
    }

    @Test
    fun `does not record an operation whose work failed`() {
        // given
        val operationId = OperationId.of(applicationId, "serviceTask_sendContract:1")

        // when: the work fails
        assertThatThrownBy { underTest.runOnce(operationId) { error("Contract system is down") } }
            .hasMessage("Contract system is down")

        // then: the operation is not recorded, so the retry runs the work
        assertThat(recorded).isEmpty()
    }
}
