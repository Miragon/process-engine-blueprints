package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response
import io.miragon.blueprint.application.port.outbound.BikeDealerPort
import io.miragon.blueprint.domain.leasing.LeasingApplication
import org.springframework.stereotype.Service

@Service
class OrderBikeService(
    private val bikeDealer: BikeDealerPort,
) : OrderBikeUseCase {

    override fun orderBike(application: LeasingApplication): Response {
        if (application.orderId != null) return Response.Ordered(application)
        return orderIfAvailable(application)
    }

    private fun orderIfAvailable(application: LeasingApplication): Response {
        if (!bikeDealer.checkAvailability(application.bikeId)) return Response.Unavailable
        return Response.Ordered(application.documentOrder(bikeDealer.order(application.bikeId, application.id)))
    }
}
