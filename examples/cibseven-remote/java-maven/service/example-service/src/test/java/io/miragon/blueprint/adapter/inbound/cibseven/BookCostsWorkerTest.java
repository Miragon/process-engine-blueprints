package io.miragon.blueprint.adapter.inbound.cibseven;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
    private final BookCostsWorker underTest = new BookCostsWorker(useCase);

    private final ExternalTask task = mock(ExternalTask.class);
    private final ExternalTaskService service = mock(ExternalTaskService.class);

    @Test
    @DisplayName("books the cancellation costs with the operation of the task")
    void booksTheCancellationCostsWithTheOperationOfTheTask() {
        // given: a task of a new operation
        when(task.getVariable("orderId")).thenReturn("ORDER-1");
        when(task.getActivityInstanceId()).thenReturn("serviceTask_bookCosts:42");

        // when
        underTest.execute(task, service);

        // then: the costs are booked under the operation of this activity instance, and the task completed
        verify(useCase).bookCosts(new OrderId("ORDER-1"), OperationId.of(new OrderId("ORDER-1"), "serviceTask_bookCosts:42"));
        verify(service).complete(task, Map.of());
    }
}
