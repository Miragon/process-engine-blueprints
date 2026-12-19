package io.miragon.common.architecture.fixture.hexagon.application.port.outbound

import io.miragon.common.architecture.fixture.hexagon.domain.Bike

interface BikeRepository {
    fun find(bikeId: String): Bike?
}
