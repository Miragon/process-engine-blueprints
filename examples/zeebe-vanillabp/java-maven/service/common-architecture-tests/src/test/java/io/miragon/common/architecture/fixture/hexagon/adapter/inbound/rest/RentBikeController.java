package io.miragon.common.architecture.fixture.hexagon.adapter.inbound.rest;

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase;

public class RentBikeController {

    private final RentBikeUseCase rentBikeUseCase;

    public RentBikeController(RentBikeUseCase rentBikeUseCase) {
        this.rentBikeUseCase = rentBikeUseCase;
    }

    public RentBikeUseCase.Response rent(String bikeId) {
        return rentBikeUseCase.rent(bikeId);
    }
}
