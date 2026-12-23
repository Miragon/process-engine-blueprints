package io.miragon.common.architecture.fixture.hexagon.application.service;

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase;
import io.miragon.common.architecture.fixture.hexagon.application.port.outbound.BikeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation = Propagation.REQUIRED, isolation = Isolation.DEFAULT)
public class RentBikeService implements RentBikeUseCase {

    private final BikeRepository bikeRepository;

    public RentBikeService(BikeRepository bikeRepository) {
        this.bikeRepository = bikeRepository;
    }

    @Override
    public Response rent(String bikeId) {
        return new Response(bikeRepository.find(bikeId).orElseThrow());
    }
}
