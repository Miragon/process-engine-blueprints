package io.miragon.blueprint.application.port.outbound

import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId

/**
 * Outbound port to the (simulated) bike dealer: it answers whether a bike is in stock, places the
 * order, and handles cancelling a placed order. Implemented by an infrastructure adapter, so the
 * dealer rules live outside the domain.
 */
interface BikeDealerPort {
    fun checkAvailability(bikeId: BikeId): Boolean

    /**
     * Orders the bike for the application. The dealer treats application and bike together as the
     * idempotency key: a repeated call returns the order it placed first instead of placing a second one.
     * A different bike for the same application is a new order.
     */
    fun order(bikeId: BikeId, applicationId: ApplicationId): OrderId

    /** Asks the dealer whether a placed order can still be cancelled. */
    fun requestCancellation(orderId: OrderId): Boolean

    /** Books the costs the dealer charges for cancelling a placed order, once per order. */
    fun bookCancellationCosts(orderId: OrderId)
}
