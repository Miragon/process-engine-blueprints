package io.miragon.common.architecture.fixture.hexagon.adapter.outbound.db;

import io.miragon.common.architecture.fixture.hexagon.application.port.outbound.BikeRepository;
import io.miragon.common.architecture.fixture.hexagon.domain.Bike;
import java.util.Map;
import java.util.Optional;

public class BikePersistenceAdapter implements BikeRepository {

    private final Map<String, Bike> bikes;

    public BikePersistenceAdapter(Map<String, Bike> bikes) {
        this.bikes = bikes;
    }

    @Override
    public Optional<Bike> find(String bikeId) {
        return Optional.ofNullable(bikes.get(bikeId));
    }
}
