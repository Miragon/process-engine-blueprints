package io.miragon.blueprint.adapter.inbound.workflow

import io.miragon.blueprint.adapter.process.Errors
import io.miragon.blueprint.adapter.process.ServiceTasks
import io.miragon.blueprint.adapter.process.LeasingApplicationAggregate
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response
import io.vanillabp.spi.service.TaskException
import io.vanillabp.spi.service.WorkflowTask
import org.springframework.stereotype.Component

@Component
class OrderBikeTask(
    private val useCase: OrderBikeUseCase,
) : BikeLeasingWorkflow() {

    @WorkflowTask(taskDefinition = ServiceTasks.MIRAVELO_ORDER_BIKE)
    fun orderBike(aggregate: LeasingApplicationAggregate) {
        val application = aggregate.toDomain()
        when (val response = useCase.orderBike(application)) {
            is Response.Ordered -> aggregate.adopt(response.application)
            Response.Unavailable ->
                throw TaskException("Bike ${application.bikeId.value} is not available at the dealer", Errors.BIKE_UNAVAILABLE.code)
        }
    }
}
