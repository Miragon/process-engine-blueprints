package io.miragon.blueprint.adapter.outbound.dealer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BikeDealerAdapterTest {

    private final BikeDealerAdapter underTest = new BikeDealerAdapter();
    private final ApplicationId applicationId = ApplicationId.of("123e4567-e89b-12d3-a456-426614174000");

    @Test
    @DisplayName("a bike outside the out-of-stock list is available")
    void aBikeOutsideTheOutOfStockListIsAvailable() {
        // given: a regularly stocked bike / when-then: the dealer reports it as available
        assertThat(underTest.checkAvailability(new BikeId("BIKE-900"))).isTrue();
    }

    @Test
    @DisplayName("the out-of-stock demo bike is unavailable")
    void theOutOfStockDemoBikeIsUnavailable() {
        // given: the sentinel out-of-stock bike / when-then: the dealer reports it as unavailable
        assertThat(underTest.checkAvailability(new BikeId("BIKE-OOS"))).isFalse();
    }

    @Test
    @DisplayName("order returns the first order when the same bike is ordered again for the same application")
    void orderReturnsTheFirstOrderWhenTheSameBikeIsOrderedAgainForTheSameApplication() {
        // given: the same bike ordered twice for the same application
        OrderId first = underTest.order(new BikeId("BIKE-900"), applicationId);
        OrderId second = underTest.order(new BikeId("BIKE-900"), applicationId);
        // then: the dealer deduplicates the call and answers with the order it placed first
        assertThat(first.value()).startsWith("ORDER-");
        assertThat(second).isEqualTo(first);
    }

    @Test
    @DisplayName("order places a new order for another bike or another application")
    void orderPlacesANewOrderForAnotherBikeOrAnotherApplication() {
        // given: an order of a bike for an application
        OrderId first = underTest.order(new BikeId("BIKE-900"), applicationId);
        // when: an alternative bike is ordered, or the bike is ordered for another application
        OrderId alternative = underTest.order(new BikeId("BIKE-901"), applicationId);
        OrderId otherApplication =
                underTest.order(new BikeId("BIKE-900"), ApplicationId.of("123e4567-e89b-12d3-a456-426614174001"));
        // then: each is an order of its own
        assertThat(List.of(first, alternative, otherApplication)).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("the incident-demo bike stays available so the flow reaches the order step")
    void theIncidentDemoBikeStaysAvailableSoTheFlowReachesTheOrderStep() {
        // given: the poison bike used by the incident demo / when-then: it is not on the out-of-stock
        // list, so the process reaches serviceTask_orderBike (where the dealer then fails) instead of
        // taking the out-of-stock branch
        assertThat(underTest.checkAvailability(new BikeId("BIKE-FAIL"))).isTrue();
    }

    @Test
    @DisplayName("ordering the incident-demo bike fails as a simulated dealer outage")
    void orderingTheIncidentDemoBikeFailsAsASimulatedDealerOutage() {
        // given: the poison bike / when-then: the dealer call throws so the order job fails → incident
        assertThatThrownBy(() -> underTest.order(new BikeId("BIKE-FAIL"), applicationId))
                .isInstanceOf(BikeDealerAdapter.DealerUnavailableException.class)
                .hasMessage("Bike dealer API unavailable for BIKE-FAIL (simulated demo outage)");
    }

    @Test
    @DisplayName("requestCancellation reports an order of a stocked bike as cancellable")
    void requestCancellationReportsAnOrderOfAStockedBikeAsCancellable() {
        // given: an order of a regularly stocked bike
        OrderId orderId = underTest.order(new BikeId("BIKE-900"), applicationId);
        // when-then: the dealer allows its cancellation
        assertThat(underTest.requestCancellation(orderId)).isTrue();
    }

    @Test
    @DisplayName("requestCancellation refuses to cancel an order of the custom-build demo bike")
    void requestCancellationRefusesToCancelAnOrderOfTheCustomBuildDemoBike() {
        // given: an order of the custom build
        OrderId orderId = underTest.order(new BikeId("BIKE-CUSTOM"), applicationId);
        // when-then: the dealer refuses its cancellation, so the return has to be clarified
        assertThat(underTest.requestCancellation(orderId)).isFalse();
    }

    @Test
    @DisplayName("bookCancellationCosts runs without error")
    void bookCancellationCostsRunsWithoutError() {
        // given: a placed order / when-then: booking the dealer's costs runs without error
        assertThatCode(() -> underTest.bookCancellationCosts(new OrderId("ORDER-900"))).doesNotThrowAnyException();
    }
}
