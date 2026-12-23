package io.miragon.common.architecture.fixture.violation.hexagon.adapter.process

import org.springframework.context.ApplicationEventPublisher

/** Breaks workflows depend on nothing but Temporal: a side effect belongs in an activity. */
class BikeStatusMapper(
    private val events: ApplicationEventPublisher,
) {
    fun announce(bikeId: String) = events.publishEvent(bikeId)
}
