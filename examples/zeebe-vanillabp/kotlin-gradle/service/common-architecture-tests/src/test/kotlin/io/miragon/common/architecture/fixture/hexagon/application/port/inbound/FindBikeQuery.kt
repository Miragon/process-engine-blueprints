package io.miragon.common.architecture.fixture.hexagon.application.port.inbound

import io.miragon.common.architecture.fixture.hexagon.domain.Bike

interface FindBikeQuery {
    fun find(bikeId: String): Bike?
}
