package io.miragon.common.architecture.fixture.violation.hexagon.application.service;

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.FindBikeQuery;
import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase;
import io.miragon.common.architecture.fixture.hexagon.domain.Bike;
import java.util.Map;
import java.util.Optional;

/** Breaks a service implements exactly one inbound port. */
public class RentAndFindBikeService implements RentBikeUseCase, FindBikeQuery {

    private final Map<String, Bike> bikes;

    public RentAndFindBikeService(Map<String, Bike> bikes) {
        this.bikes = bikes;
    }

    @Override
    public Response rent(String bikeId) {
        return new Response(find(bikeId).orElseThrow());
    }

    @Override
    public Optional<Bike> find(String bikeId) {
        return Optional.ofNullable(bikes.get(bikeId));
    }
}
