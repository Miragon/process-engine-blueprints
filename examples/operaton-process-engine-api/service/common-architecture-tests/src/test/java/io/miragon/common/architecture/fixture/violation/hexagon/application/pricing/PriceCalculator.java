package io.miragon.common.architecture.fixture.violation.hexagon.application.pricing;

/** Breaks application classes reside in service or port packages. */
public record PriceCalculator(int dailyRate) {
}
