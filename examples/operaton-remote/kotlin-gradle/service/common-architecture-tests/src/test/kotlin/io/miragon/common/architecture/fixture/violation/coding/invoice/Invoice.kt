package io.miragon.common.architecture.fixture.violation.coding.invoice

import io.miragon.common.architecture.fixture.violation.coding.rental.Rental

/** Breaks freedom of cycles, together with [Rental]. */
class Invoice(
    val rental: Rental,
)
