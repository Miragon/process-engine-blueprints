package io.miragon.blueprint.adapter.inbound.fluxnova

import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.adapter.process.Errors
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import org.finos.fluxnova.bpm.engine.delegate.BpmnError
import org.finos.fluxnova.bpm.engine.delegate.DelegateExecution
import org.springframework.stereotype.Component

@Component
class OrderBikeDelegate(
    private val useCase: OrderBikeUseCase,
) : BaseDelegate() {

    override fun executeTask(execution: DelegateExecution) {
        val bikeId = execution.getVariable(FlowNodes.ServiceTaskOrderBike.Variables.BIKE_ID.value) as String
        when (val response = useCase.orderBike(ApplicationId.of(execution.processBusinessKey), BikeId(bikeId))) {
            is Response.Ordered ->
                execution.setVariable(FlowNodes.ServiceTaskOrderBike.Variables.ORDER_ID.value, response.orderId.value)
            Response.Unavailable ->
                throw BpmnError(Errors.BIKE_UNAVAILABLE.code, "Bike $bikeId is not available at the dealer")
        }
    }
}
