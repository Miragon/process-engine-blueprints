package io.miragon.common.architecture.fixture.violation.naming.application.port.outbound;

import java.util.Optional;

/** Breaks the naming of outbound ports. */
public interface BikeStore {

    Optional<String> find(String bikeId);
}
