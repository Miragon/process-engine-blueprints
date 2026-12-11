package io.miragon.blueprint.adapter.inbound.cibseven

import dev.bpmcrafters.processengine.worker.BpmnErrorOccurred
import dev.bpmcrafters.processengine.worker.ProcessEngineWorker
import dev.bpmcrafters.processengine.worker.Variable
import io.miragon.blueprint.adapter.process.Errors
import io.miragon.blueprint.adapter.process.ServiceTasks
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import org.springframework.stereotype.Component

/**
 * Consumes the `orderBike` external task and returns the placed order as the process variable
 * `orderId`, which the order compensation later reuses. An out-of-stock bike is reported to the engine
 * as the BPMN error `bikeUnavailable`, which the order task's boundary event catches — leaving the
 * task this way registers no order compensation.
 *
 * Unlike the other workers it is not `@Transactional`, so its task is completed after the order service has
 * committed, not in the same transaction. process-engine-worker runs a transactional worker in a `TransactionTemplate`,
 * which rolls back on every exception, the `BpmnErrorOccurred` above included. That would undo the bike that
 * `OrderBikeService` keeps on the application through the `BikeUnavailableException` (`noRollbackFor`,
 * `BikeUnavailableTransactionTest`). A completion lost after that commit delivers the task again, and the service
 * returns the stored order instead of ordering a second bike.
 */
@Component
class OrderBikeWorker(
    private val useCase: OrderBikeUseCase,
) {

    @ProcessEngineWorker(topic = ServiceTasks.ORDER_BIKE)
    fun orderBike(@Variable applicationId: String, @Variable bikeId: String): Map<String, Any?> {
        return when (val response = useCase.orderBike(ApplicationId.of(applicationId), BikeId(bikeId))) {
            is Response.Ordered -> mapOf(FlowNodes.ServiceTaskOrderBike.Variables.ORDER_ID.value to response.orderId.value)
            Response.Unavailable -> throw BpmnErrorOccurred(
                "Bike $bikeId is not available at the dealer",
                Errors.BIKE_UNAVAILABLE.code,
                emptyMap(),
            )
        }
    }
}
