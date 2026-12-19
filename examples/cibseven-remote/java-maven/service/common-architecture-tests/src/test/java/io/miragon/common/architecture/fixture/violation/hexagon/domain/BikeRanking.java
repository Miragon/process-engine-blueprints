package io.miragon.common.architecture.fixture.violation.hexagon.domain;

import io.miragon.common.architecture.fixture.hexagon.application.port.outbound.BikeRepository;

/** Breaks the layers: the domain reaches an outbound port. */
public class BikeRanking {

    private final BikeRepository bikeRepository;

    public BikeRanking(BikeRepository bikeRepository) {
        this.bikeRepository = bikeRepository;
    }

    public boolean isRentable(String bikeId) {
        return bikeRepository.find(bikeId).isPresent();
    }
}
