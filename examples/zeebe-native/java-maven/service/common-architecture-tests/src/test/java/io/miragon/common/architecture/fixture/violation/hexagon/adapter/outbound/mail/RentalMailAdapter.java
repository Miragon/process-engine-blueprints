package io.miragon.common.architecture.fixture.violation.hexagon.adapter.outbound.mail;

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase;
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.outbound.db.RentalPersistenceAdapter;

/** Breaks adapters do not depend on each other. */
public class RentalMailAdapter {

    private final RentalPersistenceAdapter rentalPersistenceAdapter;

    public RentalMailAdapter(RentalPersistenceAdapter rentalPersistenceAdapter) {
        this.rentalPersistenceAdapter = rentalPersistenceAdapter;
    }

    public RentBikeUseCase.Response confirm(String bikeId) {
        return rentalPersistenceAdapter.rentAgain(bikeId);
    }
}
