package io.miragon.blueprint.adapter.inbound.operaton;

import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.adapter.process.Errors;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import java.util.Map;
import org.operaton.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.operaton.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;

@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_ORDER_BIKE)
public class OrderBikeWorker extends BaseExternalTaskWorker {

    // Incident demo: the order task is its own external task (its own unit of work), so a dealer
    // "outage" for BIKE-FAIL fails this task specifically. Retry it 3 times, 10s apart, so the
    // countdown is visible in the Operaton Cockpit before an incident is raised on serviceTask_orderBike
    // (~30s) — the remote counterpart to a delegate's `failedJobRetryTimeCycle` R3/PT10S. This is the
    // only worker that retries; every other task keeps the base "fail fast, raise the incident" default.
    // Reproduce it with the 06-incident-demo Bruno collection.
    private static final int FAILURE_RETRIES = 3;
    private static final long FAILURE_RETRY_TIMEOUT_MS = 10_000L;

    private final OrderBikeUseCase useCase;

    public OrderBikeWorker(OrderBikeUseCase useCase) {
        this.useCase = useCase;
    }

    @Override
    protected int failureRetries() {
        return FAILURE_RETRIES;
    }

    @Override
    protected long failureRetryTimeoutMs() {
        return FAILURE_RETRY_TIMEOUT_MS;
    }

    @Override
    protected Outcome executeTask(ExternalTask externalTask) {
        String bikeId = externalTask.getVariable(FlowNodes.ServiceTaskOrderBike.Variables.BIKE_ID.getValue());
        return switch (useCase.orderBike(ApplicationId.of(externalTask.getBusinessKey()), new BikeId(bikeId))) {
            // Output variable the order compensation later reuses.
            case Response.Ordered ordered -> Outcome.completed(
                    Map.of(FlowNodes.ServiceTaskOrderBike.Variables.ORDER_ID.getValue(), ordered.orderId().value()));
            // Leaving the task through the error boundary event registers no order compensation.
            case Response.Unavailable() -> Outcome.bpmnError(
                    Errors.BIKE_UNAVAILABLE.getCode(), "Bike " + bikeId + " is not available at the dealer");
        };
    }
}
