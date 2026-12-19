package io.miragon.common.architecture.fixture.hexagon.adapter.process

/** A workflow may live in adapter.process; it depends on nothing but Temporal. */
interface BikeRentalWorkflow {
    fun rent(bikeId: String)
}
