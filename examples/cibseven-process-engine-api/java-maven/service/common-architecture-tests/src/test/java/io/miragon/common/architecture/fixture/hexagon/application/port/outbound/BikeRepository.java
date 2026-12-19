package io.miragon.common.architecture.fixture.hexagon.application.port.outbound;

import io.miragon.common.architecture.fixture.hexagon.domain.Bike;
import java.util.Optional;

public interface BikeRepository {

    Optional<Bike> find(String bikeId);
}
