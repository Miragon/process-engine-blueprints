package io.miragon.blueprint.application.port.inbound;

import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;

public interface OrderBikeUseCase {

    Response orderBike(ApplicationId id, BikeId bikeId);

    /** The outcome of ordering: an unavailable bike is an expected answer of the dealer, not a failure. */
    sealed interface Response permits Response.Ordered, Response.Unavailable {

        record Ordered(OrderId orderId) implements Response {}

        record Unavailable() implements Response {}
    }
}
