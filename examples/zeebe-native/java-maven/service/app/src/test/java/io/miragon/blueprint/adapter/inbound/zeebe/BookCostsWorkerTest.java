package io.miragon.blueprint.adapter.inbound.zeebe;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.camunda.client.api.response.ActivatedJob;
import io.miragon.blueprint.IdempotentOperationExecutor;
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.operation.OperationId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BookCostsWorkerTest {

    private final BookCancellationCostsUseCase useCase = mock(BookCancellationCostsUseCase.class);

    private final IdempotentOperationExecutor operations = mock(IdempotentOperationExecutor.class);

    private final BookCostsWorker worker = new BookCostsWorker(useCase, operations);

    private final ActivatedJob job = mock(ActivatedJob.class);

    @BeforeEach
    void runTheWorkOfEveryOperation() {
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return null;
        }).when(operations).runOnce(any(), any());
        when(job.getElementId()).thenReturn("serviceTask_bookCosts");
        when(job.getElementInstanceKey()).thenReturn(42L);
    }

    @Test
    @DisplayName("books the cancellation costs once per operation of the job")
    void booksTheCancellationCostsOncePerOperationOfTheJob() {
        // given
        OrderId id = new OrderId("ORDER-1");

        // when
        worker.handle(job, id.value());

        // then
        verify(operations).runOnce(eq(OperationId.of(id, "serviceTask_bookCosts", 42L)), any());
        verify(useCase).bookCosts(id);
    }
}
