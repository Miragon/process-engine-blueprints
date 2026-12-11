package io.miragon.blueprint.adapter.inbound.operaton;

import dev.bpmcrafters.processengine.worker.ProcessEngineWorker;
import dev.bpmcrafters.processengine.worker.Variable;
import dev.bpmcrafters.processengineapi.task.CompleteTaskByErrorCmd;
import dev.bpmcrafters.processengineapi.task.CompleteTaskCmd;
import dev.bpmcrafters.processengineapi.task.ServiceTaskCompletionApi;
import dev.bpmcrafters.processengineapi.task.TaskInformation;
import io.miragon.blueprint.adapter.process.Errors;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumes the {@code orderBike} external task and completes it with the placed order as the process variable
 * {@code orderId}, which the order compensation later reuses. An out-of-stock bike completes the task with the BPMN
 * error {@code bikeUnavailable}, which the order task's boundary event catches — leaving the task this way registers
 * no order compensation.
 *
 * <p>It completes its task itself ({@code autoComplete = false}) inside its transaction, in either outcome, instead
 * of throwing {@code BpmnErrorOccurred}: process-engine-worker rolls a transactional worker back on every exception,
 * which would undo the alternative bike {@code OrderBikeService} stores on the application. So the stored bike, the
 * order or the BPMN error, and the completion commit or roll back together.
 */
@Component
public class OrderBikeWorker {

    private final OrderBikeUseCase useCase;
    private final ServiceTaskCompletionApi taskCompletion;

    public OrderBikeWorker(OrderBikeUseCase useCase, ServiceTaskCompletionApi taskCompletion) {
        this.useCase = useCase;
        this.taskCompletion = taskCompletion;
    }

    @Transactional
    @ProcessEngineWorker(topic = ServiceTasks.ORDER_BIKE, autoComplete = false)
    public void orderBike(TaskInformation task, @Variable String applicationId, @Variable String bikeId) {
        switch (useCase.orderBike(ApplicationId.of(applicationId), new BikeId(bikeId))) {
            case Response.Ordered ordered -> taskCompletion.completeTask(new CompleteTaskCmd(
                    task.getTaskId(),
                    Map.of(FlowNodes.ServiceTaskOrderBike.Variables.ORDER_ID.getValue(), ordered.orderId().value())))
                    .join();
            case Response.Unavailable() -> taskCompletion.completeTaskByError(new CompleteTaskByErrorCmd(
                    task.getTaskId(),
                    Errors.BIKE_UNAVAILABLE.getCode(),
                    "Bike " + bikeId + " is not available at the dealer"))
                    .join();
        }
    }
}
