package io.miragon.blueprint.application.service;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response;
import io.miragon.blueprint.application.port.outbound.BikeDealerPort;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.leasing.LeasingStatus;
import org.junit.jupiter.api.Test;

class OrderBikeServiceTest {

    private final BikeDealerPort bikeDealer = mock(BikeDealerPort.class);
    private final OrderBikeService underTest = new OrderBikeService(bikeDealer);

    @Test
    void orderBikePlacesAnOrderWhenTheDealerHasTheBikeInStock() {

        // given: an application whose bike is available at the dealer
        LeasingApplication application = testLeasingApplication().bikeId(new BikeId("BIKE-900")).build();
        when(bikeDealer.checkAvailability(application.bikeId())).thenReturn(true);
        when(bikeDealer.order(application.bikeId(), application.id())).thenReturn(new OrderId("ORDER-900"));

        // when: the bike is ordered
        Response response = underTest.orderBike(application);

        // then: the order id is recorded and the application moves to ORDERED
        assertThat(response)
                .isEqualTo(new Response.Ordered(testLeasingApplication()
                        .bikeId(new BikeId("BIKE-900"))
                        .orderId(new OrderId("ORDER-900"))
                        .status(LeasingStatus.ORDERED)
                        .build()));
        verify(bikeDealer).checkAvailability(application.bikeId());
        verify(bikeDealer).order(application.bikeId(), application.id());
        verifyNoMoreInteractions(bikeDealer);
    }

    @Test
    void orderBikeReportsAnOutOfStockBikeAsUnavailable() {

        // given: an application whose bike is out of stock at the dealer
        LeasingApplication application = testLeasingApplication().bikeId(new BikeId("BIKE-OOS")).build();
        when(bikeDealer.checkAvailability(application.bikeId())).thenReturn(false);

        // when / then: ordering reports the bike as unavailable and places no order
        assertThat(underTest.orderBike(application)).isEqualTo(new Response.Unavailable());
        verify(bikeDealer).checkAvailability(application.bikeId());
        verifyNoMoreInteractions(bikeDealer);
    }

    @Test
    void orderBikeDoesNotOrderASecondBikeWhenTheTaskIsDeliveredAgain() {

        // given: an application that already carries the order of an earlier delivery
        LeasingApplication application =
                testLeasingApplication().orderId(new OrderId("ORDER-900")).status(LeasingStatus.ORDERED).build();

        // when: the bike is ordered again
        Response response = underTest.orderBike(application);

        // then: the application is untouched and the dealer is not called
        assertThat(response).isEqualTo(new Response.Ordered(application));
        verifyNoInteractions(bikeDealer);
    }
}
