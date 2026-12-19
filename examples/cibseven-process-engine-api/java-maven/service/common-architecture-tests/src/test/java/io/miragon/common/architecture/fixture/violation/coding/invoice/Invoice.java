package io.miragon.common.architecture.fixture.violation.coding.invoice;

import io.miragon.common.architecture.fixture.violation.coding.rental.Rental;

/** Breaks freedom of cycles, together with {@link Rental}. */
public record Invoice(Rental rental) {
}
