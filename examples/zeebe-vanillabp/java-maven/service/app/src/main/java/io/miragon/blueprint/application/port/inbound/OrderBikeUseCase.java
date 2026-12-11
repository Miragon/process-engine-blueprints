package io.miragon.blueprint.application.port.inbound;

import io.miragon.blueprint.domain.leasing.LeasingApplication;

public interface OrderBikeUseCase {

    Response orderBike(LeasingApplication application);

    /** The outcome of ordering: an unavailable bike is an expected answer of the dealer, not a failure. */
    sealed interface Response permits Response.Ordered, Response.Unavailable {

        record Ordered(LeasingApplication application) implements Response {}

        record Unavailable() implements Response {}
    }
}
