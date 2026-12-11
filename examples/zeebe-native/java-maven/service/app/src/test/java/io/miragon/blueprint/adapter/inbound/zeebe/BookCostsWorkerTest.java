package io.miragon.blueprint.adapter.inbound.zeebe;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.camunda.client.api.response.ActivatedJob;
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.operation.OperationId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BookCostsWorkerTest {

    private final BookCancellationCostsUseCase useCase = mock(BookCancellationCostsUseCase.class);

    private final BookCostsWorker worker = new BookCostsWorker(useCase);

    private final ActivatedJob job = mock(ActivatedJob.class);

    @BeforeEach
    void describeTheJob() {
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
        verify(useCase).bookCosts(id, OperationId.of(id, "serviceTask_bookCosts", 42L));
    }
}
