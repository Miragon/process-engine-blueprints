package io.miragon.blueprint.adapter.inbound.workflow;

import io.miragon.blueprint.adapter.process.Errors;
import io.miragon.blueprint.adapter.process.LeasingApplicationAggregate;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.vanillabp.spi.service.TaskException;
import io.vanillabp.spi.service.WorkflowTask;
import org.springframework.stereotype.Component;

@Component
public class OrderBikeTask extends BikeLeasingWorkflow {

    private final OrderBikeUseCase useCase;

    public OrderBikeTask(OrderBikeUseCase useCase) {
        this.useCase = useCase;
    }

    @WorkflowTask(taskDefinition = ServiceTasks.MIRAVELO_ORDER_BIKE)
    public void orderBike(LeasingApplicationAggregate aggregate) {
        LeasingApplication application = aggregate.toDomain();
        switch (useCase.orderBike(application)) {
            case Response.Ordered ordered -> aggregate.adopt(ordered.application());
            case Response.Unavailable() -> throw new TaskException(
                    "Bike " + application.bikeId().value() + " is not available at the dealer",
                    Errors.BIKE_UNAVAILABLE.getCode());
        }
    }
}
