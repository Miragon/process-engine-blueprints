package io.miragon.common.architecture.fixture.violation.hexagon.adapter.inbound.rest;

import io.miragon.common.architecture.fixture.hexagon.application.port.outbound.BikeRepository;
import io.miragon.common.architecture.fixture.hexagon.domain.Bike;
import java.util.Map;
import java.util.Optional;

/** Breaks inbound adapters implement no outbound port. */
public class BikeStockController implements BikeRepository {

    private final Map<String, Bike> bikes;

    public BikeStockController(Map<String, Bike> bikes) {
        this.bikes = bikes;
    }

    @Override
    public Optional<Bike> find(String bikeId) {
        return Optional.ofNullable(bikes.get(bikeId));
    }
}
