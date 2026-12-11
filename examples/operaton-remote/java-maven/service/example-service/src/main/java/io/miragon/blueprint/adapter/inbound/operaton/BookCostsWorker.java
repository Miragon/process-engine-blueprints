package io.miragon.blueprint.adapter.inbound.operaton;

import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.operation.OperationId;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi.FlowNodes;
import org.operaton.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.operaton.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;

@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_BOOK_COSTS)
public class BookCostsWorker extends BaseExternalTaskWorker {

    private final BookCancellationCostsUseCase useCase;

    public BookCostsWorker(BookCancellationCostsUseCase useCase) {
        this.useCase = useCase;
    }

    @Override
    protected Outcome executeTask(ExternalTask externalTask) {
        // `orderId` is handed to the cancelBikeOrder sub-process by the calling activity.
        OrderId orderId = new OrderId(externalTask.getVariable(FlowNodes.StartEventCancellationRequired.Variables.ORDER_ID.getValue()));
        useCase.bookCosts(orderId, OperationId.of(orderId, externalTask.getActivityInstanceId()));
        return Outcome.completed();
    }
}
