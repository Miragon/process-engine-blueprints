package io.miragon.blueprint.adapter.inbound.cibseven;

import dev.bpmcrafters.processengine.worker.BpmnErrorOccurred;
import dev.bpmcrafters.processengine.worker.ProcessEngineWorker;
import dev.bpmcrafters.processengine.worker.Variable;
import io.miragon.blueprint.adapter.process.Errors;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Consumes the {@code orderBike} external task and returns the placed order as the process variable
 * {@code orderId}, which the order compensation later reuses. An out-of-stock bike is reported to the
 * engine as the BPMN error {@code bikeUnavailable}, which the order task's boundary event catches —
 * leaving the task this way registers no order compensation.
 *
 * <p>Unlike the other workers it is not {@code @Transactional}, so its task is completed after the order service
 * has committed, not in the same transaction. process-engine-worker runs a transactional worker in a
 * {@code TransactionTemplate}, which rolls back on every exception, the {@code BpmnErrorOccurred} above included.
 * That would undo the bike that {@code OrderBikeService} keeps on the application through the
 * {@code BikeUnavailableException} ({@code noRollbackFor}, {@code BikeUnavailableTransactionTest}). A completion
 * lost after that commit delivers the task again, and the service returns the stored order instead of ordering a
 * second bike.
 */
@Component
public class OrderBikeWorker {

    private final OrderBikeUseCase useCase;

    public OrderBikeWorker(OrderBikeUseCase useCase) {
        this.useCase = useCase;
    }

    @ProcessEngineWorker(topic = ServiceTasks.ORDER_BIKE)
    public Map<String, Object> orderBike(@Variable String applicationId, @Variable String bikeId)
            throws BpmnErrorOccurred {
        return switch (useCase.orderBike(ApplicationId.of(applicationId), new BikeId(bikeId))) {
            case Response.Ordered ordered ->
                    Map.of(FlowNodes.ServiceTaskOrderBike.Variables.ORDER_ID.getValue(), ordered.orderId().value());
            case Response.Unavailable() -> throw new BpmnErrorOccurred(
                    "Bike " + bikeId + " is not available at the dealer", Errors.BIKE_UNAVAILABLE.getCode(), Map.of());
        };
    }
}
