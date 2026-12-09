package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase
import io.miragon.blueprint.application.port.outbound.BikeDealerPort
import io.miragon.blueprint.domain.bike.BikeUnavailableException
import io.miragon.blueprint.domain.leasing.LeasingApplication
import mu.KotlinLogging
import org.springframework.stereotype.Service

@Service
class OrderBikeService(
    private val bikeDealer: BikeDealerPort,
) : OrderBikeUseCase {

    private val log = KotlinLogging.logger {}

    override fun orderBike(application: LeasingApplication): LeasingApplication {
        if (application.orderId != null) {
            log.info { "Bike for application ${application.id} is already ordered as ${application.orderId?.value}; skipping the repeated job" }
            return application
        }
        if (!bikeDealer.checkAvailability(application.bikeId)) throw BikeUnavailableException(application.bikeId)
        return application.documentOrder(bikeDealer.order(application.bikeId))
    }
}
