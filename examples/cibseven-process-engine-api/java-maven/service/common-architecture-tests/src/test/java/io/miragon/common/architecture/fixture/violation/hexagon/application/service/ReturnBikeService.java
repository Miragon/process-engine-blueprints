package io.miragon.common.architecture.fixture.violation.hexagon.application.service;

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase;
import io.miragon.common.architecture.fixture.hexagon.application.service.RentBikeService;

/** Breaks services do not depend on each other. */
public class ReturnBikeService {

    private final RentBikeService rentBikeService;

    public ReturnBikeService(RentBikeService rentBikeService) {
        this.rentBikeService = rentBikeService;
    }

    public RentBikeUseCase.Response returnAndRentAgain(String bikeId) {
        return rentBikeService.rent(bikeId);
    }
}
