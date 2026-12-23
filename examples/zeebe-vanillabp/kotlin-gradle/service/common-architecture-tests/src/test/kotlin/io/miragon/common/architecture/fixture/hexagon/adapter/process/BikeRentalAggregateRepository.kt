package io.miragon.common.architecture.fixture.hexagon.adapter.process

/** The aggregate's repository may live in adapter.process. */
interface BikeRentalAggregateRepository {
    fun find(bikeId: String): BikeRentalAggregate?
}
