package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.outbound.BikeDealerPort;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import org.springframework.stereotype.Service;

@Service
public class OrderBikeService implements OrderBikeUseCase {

    private final BikeDealerPort bikeDealer;

    public OrderBikeService(BikeDealerPort bikeDealer) {
        this.bikeDealer = bikeDealer;
    }

    @Override
    public Response orderBike(LeasingApplication application) {
        if (application.orderId() != null) {
            return new Response.Ordered(application);
        }
        return orderIfAvailable(application);
    }

    private Response orderIfAvailable(LeasingApplication application) {
        if (!bikeDealer.checkAvailability(application.bikeId())) {
            return new Response.Unavailable();
        }
        return new Response.Ordered(application.documentOrder(bikeDealer.order(application.bikeId(), application.id())));
    }
}
