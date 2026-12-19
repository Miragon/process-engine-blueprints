package io.miragon.common.architecture.fixture.violation.hexagon.adapter.inbound.rest

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.FindBikeQuery
import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase

/** Breaks an inbound adapter calls exactly one use case. */
class RentAndFindBikeController(
    private val rentBikeUseCase: RentBikeUseCase,
    private val findBikeQuery: FindBikeQuery,
) {
    fun rentIfFound(bikeId: String) = findBikeQuery.find(bikeId)?.let { rentBikeUseCase.rent(bikeId) }
}
