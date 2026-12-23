package io.miragon.common.architecture.fixture.violation.hexagon.application.service

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase

/** Breaks a service never calls an inbound port. */
class SwapBikeService(
    private val rentBikeUseCase: RentBikeUseCase,
) {
    fun swap(bikeId: String) = rentBikeUseCase.rent(bikeId)
}
