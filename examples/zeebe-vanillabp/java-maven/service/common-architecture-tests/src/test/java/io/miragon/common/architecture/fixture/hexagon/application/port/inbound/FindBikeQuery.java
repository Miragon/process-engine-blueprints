package io.miragon.common.architecture.fixture.hexagon.application.port.inbound;

import io.miragon.common.architecture.fixture.hexagon.domain.Bike;
import java.util.Optional;

public interface FindBikeQuery {

    Optional<Bike> find(String bikeId);
}
