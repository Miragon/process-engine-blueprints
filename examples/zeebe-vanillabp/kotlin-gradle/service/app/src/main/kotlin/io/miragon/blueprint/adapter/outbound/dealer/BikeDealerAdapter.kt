package io.miragon.blueprint.adapter.outbound.dealer

import io.miragon.blueprint.application.port.outbound.BikeDealerPort
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId
import mu.KotlinLogging
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Simulated bike dealer. Availability is decided by a small deny-list of bike ids so the
 * bike-unavailable → alternative branch can be triggered deterministically. The ids mirror the Bruno
 * scenario data: `BIKE-OOS` is the out-of-stock bike the `05-bike-unavailable` collection submits,
 * `BIKE-FAIL` is the poison id the `06-incident-demo` collection uses to make the dealer "outage"
 * throw — see [order] — and `BIKE-CUSTOM` is the custom build whose order the dealer refuses to
 * cancel, see [requestCancellation].
 */
@Component
class BikeDealerAdapter : BikeDealerPort {

    private val log = KotlinLogging.logger {}

    private val outOfStockBikeIds = setOf("BIKE-OOS")

    /**
     * Demo mechanism (not a real integration fault): ordering one of these bikes makes the dealer
     * call fail as if the dealer's API were unreachable, which drives the reproducible outage demo. How
     * the failed order step is retried is up to the process engine and its inbound adapter. It stays
     * available in [checkAvailability] so the flow reaches the order step (rather than the out-of-stock branch)
     * before failing.
     */
    private val unavailableDealerBikeIds = setOf("BIKE-FAIL")

    /**
     * Demo mechanism: an order for one of these bikes cannot be cancelled, so withdrawing the
     * application takes the clarify-return branch of the cancel-bike-order process. Its order id
     * carries [NON_CANCELLABLE_ORDER_PREFIX], which keeps [requestCancellation] free of state.
     */
    private val nonCancellableBikeIds = setOf("BIKE-CUSTOM")

    override fun checkAvailability(bikeId: BikeId): Boolean {
        val available = bikeId.value !in outOfStockBikeIds
        return available
    }

    /** Derives the order id from the idempotency key, so a repeated order returns the same id without state. */
    override fun order(bikeId: BikeId, applicationId: ApplicationId): OrderId {
        if (bikeId.value in unavailableDealerBikeIds) throw DealerUnavailableException(bikeId)
        val prefix = if (bikeId.value in nonCancellableBikeIds) NON_CANCELLABLE_ORDER_PREFIX else ORDER_PREFIX
        val idempotencyKey = "${applicationId.value}/${bikeId.value}"
        val orderId = OrderId("$prefix${UUID.nameUUIDFromBytes(idempotencyKey.toByteArray())}")
        log.info { "Placed order ${orderId.value} for bike ${bikeId.value}" }
        return orderId
    }

    override fun requestCancellation(orderId: OrderId): Boolean {
        log.info { "Requesting cancellation of order ${orderId.value}" }
        return !orderId.value.startsWith(NON_CANCELLABLE_ORDER_PREFIX)
    }

    override fun bookCancellationCosts(orderId: OrderId) {
        log.info { "Booking cancellation costs for order ${orderId.value}" }
    }

    companion object {
        private const val ORDER_PREFIX = "ORDER-"
        private const val NON_CANCELLABLE_ORDER_PREFIX = "ORDER-CUSTOM-"
    }

    /**
     * Signals that the (simulated) bike dealer could not be reached while placing an order. Thrown for
     * the `BIKE-FAIL` poison id to drive the reproducible outage demo. Nested so it stays colocated with
     * the demo logic without needing an outbound-adapter naming suffix.
     */
    class DealerUnavailableException(bikeId: BikeId) :
        RuntimeException("Bike dealer API unavailable for ${bikeId.value} (simulated demo outage)")
}
