package io.miragon.common.architecture.fixture.hexagon.application.port.inbound

import io.miragon.common.architecture.fixture.hexagon.domain.Bike

interface RentBikeUseCase {
    fun rent(bikeId: String): Response

    /** A nested type of a port is no port of its own. */
    data class Response(
        val bike: Bike,
    )
}
