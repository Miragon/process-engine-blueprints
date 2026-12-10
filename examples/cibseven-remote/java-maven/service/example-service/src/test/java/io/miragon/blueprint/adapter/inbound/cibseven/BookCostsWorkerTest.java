package io.miragon.blueprint.adapter.inbound.cibseven;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.IdempotentOperationExecutor;
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.operation.OperationId;
import java.util.Map;
import org.cibseven.bpm.client.task.ExternalTask;
import org.cibseven.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BookCostsWorkerTest {

    private final BookCancellationCostsUseCase useCase = mock(BookCancellationCostsUseCase.class);
    private final IdempotentOperationExecutor operations = mock(IdempotentOperationExecutor.class);
    private final BookCostsWorker underTest = new BookCostsWorker(useCase, operations);

    private final ExternalTask task = mock(ExternalTask.class);
    private final ExternalTaskService service = mock(ExternalTaskService.class);

    @Test
    @DisplayName("books the cancellation costs once per operation of the task")
    void booksTheCancellationCostsOncePerOperationOfTheTask() {
        // given: the executor runs the work of a new operation
        when(task.getVariable("orderId")).thenReturn("ORDER-1");
        when(task.getActivityInstanceId()).thenReturn("serviceTask_bookCosts:42");
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return null;
        }).when(operations).runOnce(any(), any());

        // when
        underTest.execute(task, service);

        // then: the costs are booked under the operation of this activity instance, and the task completed
        verify(operations).runOnce(eq(OperationId.of(new OrderId("ORDER-1"), "serviceTask_bookCosts:42")), any());
        verify(useCase).bookCosts(new OrderId("ORDER-1"));
        verify(service).complete(task, Map.of());
    }
}
