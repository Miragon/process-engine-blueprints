package io.miragon.common.architecture.fixture.hexagon.adapter.inbound.rest

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase

class RentBikeController(
    private val rentBikeUseCase: RentBikeUseCase,
) {
    fun rent(bikeId: String) = rentBikeUseCase.rent(bikeId)
}
