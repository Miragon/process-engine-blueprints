package io.miragon.common.architecture.fixture.violation.hexagon.application.service

import io.miragon.common.architecture.fixture.hexagon.application.service.RentBikeService

/** Breaks services do not depend on each other. */
class ReturnBikeService(
    private val rentBikeService: RentBikeService,
) {
    fun returnAndRentAgain(bikeId: String) = rentBikeService.rent(bikeId)
}
