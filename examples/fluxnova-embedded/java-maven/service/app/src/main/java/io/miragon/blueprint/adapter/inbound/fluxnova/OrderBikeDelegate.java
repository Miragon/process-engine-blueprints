package io.miragon.blueprint.adapter.inbound.fluxnova;

import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import io.miragon.blueprint.adapter.process.Errors;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import org.finos.fluxnova.bpm.engine.delegate.BpmnError;
import org.finos.fluxnova.bpm.engine.delegate.DelegateExecution;
import org.springframework.stereotype.Component;

@Component
public class OrderBikeDelegate extends BaseDelegate {

    private final OrderBikeUseCase useCase;

    public OrderBikeDelegate(OrderBikeUseCase useCase) {
        this.useCase = useCase;
    }

    @Override
    protected void executeTask(DelegateExecution execution) {
        String bikeId = (String) execution.getVariable(FlowNodes.ServiceTaskOrderBike.Variables.BIKE_ID.getValue());
        switch (useCase.orderBike(ApplicationId.of(execution.getProcessBusinessKey()), new BikeId(bikeId))) {
            case Response.Ordered ordered -> execution.setVariable(
                    FlowNodes.ServiceTaskOrderBike.Variables.ORDER_ID.getValue(), ordered.orderId().value());
            case Response.Unavailable() -> throw new BpmnError(
                    Errors.BIKE_UNAVAILABLE.getCode(), "Bike " + bikeId + " is not available at the dealer");
        }
    }
}
