package io.miragon.common.architecture.fixture.violation.hexagon.application.service;

import org.springframework.context.ApplicationEventPublisher;

/** Breaks the application layer only orchestrates: it takes more from Spring than @Service and @Transactional. */
public class BikeEventService {

    private final ApplicationEventPublisher events;

    public BikeEventService(ApplicationEventPublisher events) {
        this.events = events;
    }

    public void announce(String bikeId) {
        events.publishEvent(bikeId);
    }
}
