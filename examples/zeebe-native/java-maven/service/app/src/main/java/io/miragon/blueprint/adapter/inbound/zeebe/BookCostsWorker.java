package io.miragon.blueprint.adapter.inbound.zeebe;

import io.camunda.client.annotation.JobWorker;
import io.camunda.client.annotation.Variable;
import io.camunda.client.api.response.ActivatedJob;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.operation.OperationId;
import org.springframework.stereotype.Component;

@Component
public class BookCostsWorker {

    private final BookCancellationCostsUseCase useCase;

    public BookCostsWorker(BookCancellationCostsUseCase useCase) {
        this.useCase = useCase;
    }

    @JobWorker(type = ServiceTasks.MIRAVELO_BOOK_COSTS)
    public void handle(ActivatedJob job, @Variable String orderId) {
        OrderId id = new OrderId(orderId);
        useCase.bookCosts(id, OperationId.of(id, job.getElementId(), job.getElementInstanceKey()));
    }
}
