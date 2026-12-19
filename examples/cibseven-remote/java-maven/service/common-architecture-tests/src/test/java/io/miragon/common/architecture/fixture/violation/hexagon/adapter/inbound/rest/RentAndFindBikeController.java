package io.miragon.common.architecture.fixture.violation.hexagon.adapter.inbound.rest;

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.FindBikeQuery;
import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase;
import java.util.Optional;

/** Breaks an inbound adapter calls exactly one use case. */
public class RentAndFindBikeController {

    private final RentBikeUseCase rentBikeUseCase;
    private final FindBikeQuery findBikeQuery;

    public RentAndFindBikeController(RentBikeUseCase rentBikeUseCase, FindBikeQuery findBikeQuery) {
        this.rentBikeUseCase = rentBikeUseCase;
        this.findBikeQuery = findBikeQuery;
    }

    public Optional<RentBikeUseCase.Response> rentIfFound(String bikeId) {
        return findBikeQuery.find(bikeId).map(bike -> rentBikeUseCase.rent(bikeId));
    }
}
