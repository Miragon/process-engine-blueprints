package io.miragon.blueprint.adapter.inbound.zeebe;

import io.camunda.client.annotation.JobWorker;
import io.camunda.client.annotation.Variable;
import io.camunda.client.api.response.ActivatedJob;
import io.miragon.blueprint.IdempotentOperationExecutor;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.operation.OperationId;
import org.springframework.stereotype.Component;

@Component
public class BookCostsWorker {

    private final BookCancellationCostsUseCase useCase;

    private final IdempotentOperationExecutor operations;

    public BookCostsWorker(BookCancellationCostsUseCase useCase, IdempotentOperationExecutor operations) {
        this.useCase = useCase;
        this.operations = operations;
    }

    @JobWorker(type = ServiceTasks.MIRAVELO_BOOK_COSTS)
    public void handle(ActivatedJob job, @Variable String orderId) {
        OrderId id = new OrderId(orderId);
        operations.runOnce(OperationId.of(id, job.getElementId(), job.getElementInstanceKey()), () -> useCase.bookCosts(id));
    }
}
