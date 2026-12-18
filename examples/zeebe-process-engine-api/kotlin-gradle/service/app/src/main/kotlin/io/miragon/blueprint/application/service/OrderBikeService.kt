package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response
import io.miragon.blueprint.application.port.outbound.BikeDealerPort
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.leasing.LeasingApplication
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class OrderBikeService(
    private val repository: LeasingApplicationRepository,
    private val bikeDealer: BikeDealerPort,
) : OrderBikeUseCase {

    /**
     * Orders the bike unless the application already carries an order: the engine delivers a job at
     * least once, so a repeated delivery returns the stored order instead of ordering a second bike. The
     * dealer deduplicates the order call itself, which covers an order whose transaction did not commit.
     * An out-of-stock bike is an expected answer: the application keeps the bike and the outcome is
     * [Response.Unavailable], so the transaction commits like any other.
     */
    override fun orderBike(id: ApplicationId, bikeId: BikeId): Response {
        val storedApplication = repository.findById(id) ?: throw ApplicationNotFoundException(id)
        val existingOrderId = storedApplication.orderId
        if (existingOrderId != null) return Response.Ordered(existingOrderId)
        return orderIfAvailable(storedApplication.selectAlternative(bikeId))
    }

    private fun orderIfAvailable(application: LeasingApplication): Response {
        if (!bikeDealer.checkAvailability(application.bikeId)) {
            repository.save(application)
            return Response.Unavailable
        }
        val orderId = bikeDealer.order(application.bikeId, application.id)
        repository.save(application.documentOrder(orderId))
        return Response.Ordered(orderId)
    }
}
