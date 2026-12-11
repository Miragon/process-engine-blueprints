package io.miragon.blueprint.application.port.inbound

import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.bike.OrderId

interface OrderBikeUseCase {
    fun orderBike(id: ApplicationId, bikeId: BikeId): Response

    /** The outcome of ordering: an unavailable bike is an expected answer of the dealer, not a failure. */
    sealed interface Response {
        data class Ordered(val orderId: OrderId) : Response

        data object Unavailable : Response
    }
}
