package io.miragon.common.architecture.fixture.violation.coding.rental;

import io.miragon.common.architecture.fixture.violation.coding.invoice.Invoice;

/** Breaks freedom of cycles, together with {@link Invoice}. */
public record Rental(String bikeId) {

    public Invoice invoice() {
        return new Invoice(this);
    }
}
