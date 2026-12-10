package io.miragon.blueprint.adapter.inbound.cibseven;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.IdempotentOperationExecutor;
import io.miragon.blueprint.application.port.inbound.SendContractUseCase;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;
import java.util.Map;
import java.util.UUID;
import org.cibseven.bpm.client.task.ExternalTask;
import org.cibseven.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SendContractWorkerTest {

    private final SendContractUseCase useCase = mock(SendContractUseCase.class);
    private final IdempotentOperationExecutor operations = mock(IdempotentOperationExecutor.class);
    private final SendContractWorker underTest = new SendContractWorker(useCase, operations);

    private final ApplicationId applicationId = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));
    private final ExternalTask task = mock(ExternalTask.class);
    private final ExternalTaskService service = mock(ExternalTaskService.class);

    @Test
    @DisplayName("delegates to the use case once per operation of the task")
    void delegatesToTheUseCaseOncePerOperationOfTheTask() {
        // given: the executor runs the work of a new operation
        when(task.getBusinessKey()).thenReturn(applicationId.value().toString());
        when(task.getActivityInstanceId()).thenReturn("serviceTask_sendContract:42");
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return null;
        }).when(operations).runOnce(any(), any());

        // when
        underTest.execute(task, service);

        // then: the contract is sent under the operation of this activity instance, and the task completed
        verify(operations).runOnce(eq(OperationId.of(applicationId, "serviceTask_sendContract:42")), any());
        verify(useCase).sendContract(applicationId);
        verify(service).complete(task, Map.of());
    }
}
