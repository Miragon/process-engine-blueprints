package io.miragon.blueprint.adapter.inbound.cibseven

import dev.bpmcrafters.processengine.worker.ProcessEngineWorker
import dev.bpmcrafters.processengine.worker.Variable
import dev.bpmcrafters.processengineapi.task.CompleteTaskByErrorCmd
import dev.bpmcrafters.processengineapi.task.CompleteTaskCmd
import dev.bpmcrafters.processengineapi.task.ServiceTaskCompletionApi
import dev.bpmcrafters.processengineapi.task.TaskInformation
import io.miragon.blueprint.adapter.process.Errors
import io.miragon.blueprint.adapter.process.ServiceTasks
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/**
 * Consumes the `orderBike` external task and completes it with the placed order as the process variable
 * `orderId`, which the order compensation later reuses. An out-of-stock bike completes the task with the BPMN
 * error `bikeUnavailable`, which the order task's boundary event catches — leaving the task this way registers no
 * order compensation.
 *
 * It completes its task itself (`autoComplete = false`) inside its transaction, in either outcome, instead of
 * throwing `BpmnErrorOccurred`: process-engine-worker rolls a transactional worker back on every exception, which
 * would undo the alternative bike `OrderBikeService` stores on the application. So the stored bike, the order or the
 * BPMN error, and the completion commit or roll back together.
 */
@Component
class OrderBikeWorker(
    private val useCase: OrderBikeUseCase,
    private val taskCompletion: ServiceTaskCompletionApi,
) {

    @Transactional
    @ProcessEngineWorker(topic = ServiceTasks.ORDER_BIKE, autoComplete = false)
    fun orderBike(task: TaskInformation, @Variable applicationId: String, @Variable bikeId: String) {
        when (val response = useCase.orderBike(ApplicationId.of(applicationId), BikeId(bikeId))) {
            is Response.Ordered -> taskCompletion.completeTask(
                CompleteTaskCmd(
                    task.taskId,
                    mapOf(FlowNodes.ServiceTaskOrderBike.Variables.ORDER_ID.value to response.orderId.value),
                ),
            ).join()
            Response.Unavailable -> taskCompletion.completeTaskByError(
                CompleteTaskByErrorCmd(
                    task.taskId,
                    Errors.BIKE_UNAVAILABLE.code,
                    "Bike $bikeId is not available at the dealer",
                ),
            ).join()
        }
    }
}
