package io.miragon.common.architecture.fixture.hexagon.application.port.inbound;

import io.miragon.common.architecture.fixture.hexagon.domain.Bike;

public interface RentBikeUseCase {

    Response rent(String bikeId);

    /** A nested type of a port is no port of its own. */
    record Response(Bike bike) {
    }
}
