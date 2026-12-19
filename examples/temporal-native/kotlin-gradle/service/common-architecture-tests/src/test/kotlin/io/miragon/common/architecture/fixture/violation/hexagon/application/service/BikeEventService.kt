package io.miragon.common.architecture.fixture.violation.hexagon.application.service

import org.springframework.context.ApplicationEventPublisher

/** Breaks the application layer only orchestrates: it takes more from Spring than @Service and @Transactional. */
class BikeEventService(
    private val events: ApplicationEventPublisher,
) {
    fun announce(bikeId: String) = events.publishEvent(bikeId)
}
