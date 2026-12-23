package io.miragon.common.architecture.fixture.violation.coding.rental

import io.miragon.common.architecture.fixture.violation.coding.invoice.Invoice

/** Breaks freedom of cycles, together with [Invoice]. */
class Rental(
    val bikeId: String,
) {
    fun invoice() = Invoice(this)
}
