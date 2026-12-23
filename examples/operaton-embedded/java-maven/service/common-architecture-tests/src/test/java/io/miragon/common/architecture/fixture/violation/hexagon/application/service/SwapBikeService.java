package io.miragon.common.architecture.fixture.violation.hexagon.application.service;

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase;

/** Breaks a service never calls an inbound port. */
public class SwapBikeService {

    private final RentBikeUseCase rentBikeUseCase;

    public SwapBikeService(RentBikeUseCase rentBikeUseCase) {
        this.rentBikeUseCase = rentBikeUseCase;
    }

    public RentBikeUseCase.Response swap(String bikeId) {
        return rentBikeUseCase.rent(bikeId);
    }
}
