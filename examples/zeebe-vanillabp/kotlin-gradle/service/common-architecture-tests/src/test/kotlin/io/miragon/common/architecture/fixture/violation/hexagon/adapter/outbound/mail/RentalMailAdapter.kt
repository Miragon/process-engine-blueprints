package io.miragon.common.architecture.fixture.violation.hexagon.adapter.outbound.mail

import io.miragon.common.architecture.fixture.violation.hexagon.adapter.outbound.db.RentalPersistenceAdapter

/** Breaks adapters do not depend on each other. */
class RentalMailAdapter(
    private val rentalPersistenceAdapter: RentalPersistenceAdapter,
) {
    fun confirm(bikeId: String) = rentalPersistenceAdapter.rentAgain(bikeId)
}
