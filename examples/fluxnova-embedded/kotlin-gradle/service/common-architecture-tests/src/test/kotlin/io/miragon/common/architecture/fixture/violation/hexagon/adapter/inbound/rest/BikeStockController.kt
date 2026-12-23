package io.miragon.common.architecture.fixture.violation.hexagon.adapter.inbound.rest

import io.miragon.common.architecture.fixture.hexagon.application.port.outbound.BikeRepository
import io.miragon.common.architecture.fixture.hexagon.domain.Bike

/** Breaks inbound adapters implement no outbound port. */
class BikeStockController(
    private val bikes: Map<String, Bike>,
) : BikeRepository {
    override fun find(bikeId: String) = bikes[bikeId]
}
