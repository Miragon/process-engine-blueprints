package io.miragon.common.architecture.fixture.violation.hexagon.adapter.outbound.db;

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase;

/** Breaks outbound adapters never call a use case. */
public class RentalPersistenceAdapter {

    private final RentBikeUseCase rentBikeUseCase;

    public RentalPersistenceAdapter(RentBikeUseCase rentBikeUseCase) {
        this.rentBikeUseCase = rentBikeUseCase;
    }

    public RentBikeUseCase.Response rentAgain(String bikeId) {
        return rentBikeUseCase.rent(bikeId);
    }
}
