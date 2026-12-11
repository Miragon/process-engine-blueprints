package io.miragon.blueprint.application.port.inbound

import io.miragon.blueprint.domain.leasing.LeasingApplication

interface OrderBikeUseCase {
    fun orderBike(application: LeasingApplication): Response

    /** The outcome of ordering: an unavailable bike is an expected answer of the dealer, not a failure. */
    sealed interface Response {
        data class Ordered(val application: LeasingApplication) : Response

        data object Unavailable : Response
    }
}
