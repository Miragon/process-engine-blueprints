package io.miragon.common.architecture.fixture.violation.naming.application.port.outbound

/** Breaks the naming of outbound ports. */
interface BikeStore {
    fun find(bikeId: String): String?
}
