package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.outbound.BikeDealerPort;
import io.miragon.blueprint.domain.bike.BikeUnavailableException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class OrderBikeService implements OrderBikeUseCase {

    private static final Logger log = LoggerFactory.getLogger(OrderBikeService.class);

    private final BikeDealerPort bikeDealer;

    public OrderBikeService(BikeDealerPort bikeDealer) {
        this.bikeDealer = bikeDealer;
    }

    @Override
    public LeasingApplication orderBike(LeasingApplication application) {
        if (application.orderId() != null) {
            log.info("Bike for application {} is already ordered as {}; skipping the repeated job",
                    application.id(), application.orderId().value());
            return application;
        }
        if (!bikeDealer.checkAvailability(application.bikeId())) {
            throw new BikeUnavailableException(application.bikeId());
        }
        return application.documentOrder(bikeDealer.order(application.bikeId()));
    }
}
