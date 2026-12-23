package io.miragon.common.architecture.fixture.hexagon.adapter.process;

import java.util.Optional;

/** The aggregate's repository may live in adapter.process. */
public interface BikeRentalAggregateRepository {

    Optional<BikeRentalAggregate> find(String bikeId);
}
