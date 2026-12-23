package io.miragon.common.architecture.fixture.violation.naming.application.port.inbound

/** Breaks the naming of inbound ports. */
interface BikeRental {
    fun rent(bikeId: String): String
}
