package io.miragon.common.architecture.fixture.violation.hexagon.domain

import io.miragon.common.architecture.fixture.hexagon.application.port.outbound.BikeRepository

/** Breaks the layers: the domain reaches an outbound port. */
class BikeRanking(
    private val bikeRepository: BikeRepository,
) {
    fun isRentable(bikeId: String) = bikeRepository.find(bikeId) != null
}
