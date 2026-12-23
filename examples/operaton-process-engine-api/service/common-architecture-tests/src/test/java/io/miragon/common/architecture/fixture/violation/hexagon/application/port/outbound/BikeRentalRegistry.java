package io.miragon.common.architecture.fixture.violation.hexagon.application.port.outbound;

import io.miragon.common.architecture.fixture.hexagon.application.service.RentBikeService;

/** Breaks ports do not depend on services. */
public interface BikeRentalRegistry {

    RentBikeService serviceFor(String bikeId);
}
