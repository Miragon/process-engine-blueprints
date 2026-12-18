package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.outbound.BikeDealerPort;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class OrderBikeService implements OrderBikeUseCase {

    private final LeasingApplicationRepository repository;
    private final BikeDealerPort bikeDealer;

    public OrderBikeService(LeasingApplicationRepository repository, BikeDealerPort bikeDealer) {
        this.repository = repository;
        this.bikeDealer = bikeDealer;
    }

    /**
     * Orders the bike unless the application already carries an order: the engine delivers a job at
     * least once, so a repeated delivery returns the stored order instead of ordering a second bike. The
     * dealer deduplicates the order call itself, which covers an order whose transaction did not commit.
     * An out-of-stock bike is an expected answer: the application keeps the bike and the outcome is
     * {@link Response.Unavailable}, so the transaction commits like any other.
     */
    @Override
    public Response orderBike(ApplicationId id, BikeId bikeId) {
        LeasingApplication storedApplication = repository.findById(id)
                .orElseThrow(() -> new ApplicationNotFoundException(id));
        OrderId existingOrderId = storedApplication.orderId();
        if (existingOrderId != null) {
            return new Response.Ordered(existingOrderId);
        }
        return orderIfAvailable(storedApplication.selectAlternative(bikeId));
    }

    private Response orderIfAvailable(LeasingApplication application) {
        if (!bikeDealer.checkAvailability(application.bikeId())) {
            repository.save(application);
            return new Response.Unavailable();
        }
        OrderId orderId = bikeDealer.order(application.bikeId(), application.id());
        repository.save(application.documentOrder(orderId));
        return new Response.Ordered(orderId);
    }
}
