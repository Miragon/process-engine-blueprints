package io.miragon.common.architecture.fixture.violation.hexagon.adapter.outbound.db

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase

/** Breaks outbound adapters never call a use case. */
class RentalPersistenceAdapter(
    private val rentBikeUseCase: RentBikeUseCase,
) {
    fun rentAgain(bikeId: String) = rentBikeUseCase.rent(bikeId)
}
