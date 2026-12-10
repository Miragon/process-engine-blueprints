package io.miragon.blueprint.adapter.inbound.zeebe;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.camunda.client.api.response.ActivatedJob;
import io.miragon.blueprint.IdempotentOperationExecutor;
import io.miragon.blueprint.application.port.inbound.SendCancellationConfirmationUseCase;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SendCancellationConfirmationWorkerTest {

    private final SendCancellationConfirmationUseCase useCase = mock(SendCancellationConfirmationUseCase.class);

    private final IdempotentOperationExecutor operations = mock(IdempotentOperationExecutor.class);

    private final SendCancellationConfirmationWorker worker = new SendCancellationConfirmationWorker(useCase, operations);

    private final ActivatedJob job = mock(ActivatedJob.class);

    @BeforeEach
    void runTheWorkOfEveryOperation() {
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return null;
        }).when(operations).runOnce(any(), any());
        when(job.getElementId()).thenReturn("serviceTask_sendCancellationConfirmation");
        when(job.getElementInstanceKey()).thenReturn(42L);
    }

    @Test
    @DisplayName("delegates to the use case once per operation of the job")
    void delegatesToTheUseCaseOncePerOperationOfTheJob() {
        // given
        ApplicationId id = new ApplicationId(UUID.randomUUID());

        // when
        worker.handle(job, id.value().toString());

        // then
        verify(operations).runOnce(eq(OperationId.of(id, "serviceTask_sendCancellationConfirmation", 42L)), any());
        verify(useCase).sendCancellationConfirmation(id);
    }
}
