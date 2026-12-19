package io.miragon.common.architecture.fixture.hexagon.adapter.outbound.db

import io.miragon.common.architecture.fixture.hexagon.application.port.outbound.BikeRepository
import io.miragon.common.architecture.fixture.hexagon.domain.Bike

class BikePersistenceAdapter(
    private val bikes: Map<String, Bike>,
) : BikeRepository {
    override fun find(bikeId: String) = bikes[bikeId]
}
