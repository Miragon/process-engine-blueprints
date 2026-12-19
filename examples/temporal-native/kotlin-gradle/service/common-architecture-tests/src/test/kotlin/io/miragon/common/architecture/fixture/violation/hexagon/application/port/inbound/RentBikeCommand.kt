package io.miragon.common.architecture.fixture.violation.hexagon.application.port.inbound

/** Breaks ports are interfaces: a top-level class in a port package. */
data class RentBikeCommand(
    val bikeId: String,
)
