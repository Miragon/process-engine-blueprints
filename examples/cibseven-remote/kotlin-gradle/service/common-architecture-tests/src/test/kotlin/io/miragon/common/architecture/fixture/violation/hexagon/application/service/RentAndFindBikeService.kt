package io.miragon.common.architecture.fixture.violation.hexagon.application.service

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.FindBikeQuery
import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase
import io.miragon.common.architecture.fixture.hexagon.domain.Bike

/** Breaks a service implements exactly one inbound port. */
class RentAndFindBikeService(
    private val bikes: Map<String, Bike>,
) : RentBikeUseCase,
    FindBikeQuery {
    override fun rent(bikeId: String) = RentBikeUseCase.Response(checkNotNull(bikes[bikeId]))

    override fun find(bikeId: String) = bikes[bikeId]
}
