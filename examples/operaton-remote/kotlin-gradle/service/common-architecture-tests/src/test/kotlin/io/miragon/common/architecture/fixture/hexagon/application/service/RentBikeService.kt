package io.miragon.common.architecture.fixture.hexagon.application.service

import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase
import io.miragon.common.architecture.fixture.hexagon.application.port.outbound.BikeRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(propagation = Propagation.REQUIRED, isolation = Isolation.DEFAULT)
class RentBikeService(
    private val bikeRepository: BikeRepository,
) : RentBikeUseCase {
    override fun rent(bikeId: String) = RentBikeUseCase.Response(checkNotNull(bikeRepository.find(bikeId)))
}
