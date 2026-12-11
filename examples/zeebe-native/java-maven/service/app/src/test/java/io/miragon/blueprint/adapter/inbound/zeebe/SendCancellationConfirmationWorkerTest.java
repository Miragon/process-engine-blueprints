package io.miragon.blueprint.adapter.inbound.zeebe;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.camunda.client.api.response.ActivatedJob;
import io.miragon.blueprint.application.port.inbound.SendCancellationConfirmationUseCase;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SendCancellationConfirmationWorkerTest {

    private final SendCancellationConfirmationUseCase useCase = mock(SendCancellationConfirmationUseCase.class);

    private final SendCancellationConfirmationWorker worker = new SendCancellationConfirmationWorker(useCase);

    private final ActivatedJob job = mock(ActivatedJob.class);

    @BeforeEach
    void describeTheJob() {
        when(job.getElementId()).thenReturn("serviceTask_sendCancellationConfirmation");
        when(job.getElementInstanceKey()).thenReturn(42L);
    }

    @Test
    @DisplayName("delegates to the use case with the operation of the job")
    void delegatesToTheUseCaseWithTheOperationOfTheJob() {
        // given
        ApplicationId id = new ApplicationId(UUID.randomUUID());

        // when
        worker.handle(job, id.value().toString());

        // then
        verify(useCase).sendCancellationConfirmation(id, OperationId.of(id, "serviceTask_sendCancellationConfirmation", 42L));
    }
}
