package io.miragon.blueprint.adapter.outbound.dealer

import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class BikeDealerAdapterTest {

    private val underTest = BikeDealerAdapter()
    private val applicationId = ApplicationId.of("123e4567-e89b-12d3-a456-426614174000")

    @Test
    fun `a bike outside the out-of-stock list is available`() {
        // given: a regularly stocked bike / when-then: the dealer reports it as available
        assertThat(underTest.checkAvailability(BikeId("BIKE-900"))).isTrue()
    }

    @Test
    fun `the out-of-stock demo bike is unavailable`() {
        // given: the sentinel out-of-stock bike / when-then: the dealer reports it as unavailable
        assertThat(underTest.checkAvailability(BikeId("BIKE-OOS"))).isFalse()
    }

    @Test
    fun `order returns the first order when the same bike is ordered again for the same application`() {
        // given: the same bike ordered twice for the same application
        val first = underTest.order(BikeId("BIKE-900"), applicationId)
        val second = underTest.order(BikeId("BIKE-900"), applicationId)
        // then: the dealer deduplicates the call and answers with the order it placed first
        assertThat(first.value).startsWith("ORDER-")
        assertThat(second).isEqualTo(first)
    }

    @Test
    fun `order places a new order for another bike or another application`() {
        // given: an order of a bike for an application
        val first = underTest.order(BikeId("BIKE-900"), applicationId)
        // when: an alternative bike is ordered, or the bike is ordered for another application
        val alternative = underTest.order(BikeId("BIKE-901"), applicationId)
        val otherApplication = underTest.order(BikeId("BIKE-900"), ApplicationId.of("123e4567-e89b-12d3-a456-426614174001"))
        // then: each is an order of its own
        assertThat(listOf(first, alternative, otherApplication)).doesNotHaveDuplicates()
    }

    @Test
    fun `the incident-demo bike stays available so the flow reaches the order step`() {
        // given: the poison bike used by the incident demo / when-then: it is not on the out-of-stock
        // list, so the process reaches serviceTask_orderBike (where the dealer then fails) instead of
        // taking the out-of-stock branch
        assertThat(underTest.checkAvailability(BikeId("BIKE-FAIL"))).isTrue()
    }

    @Test
    fun `ordering the incident-demo bike fails as a simulated dealer outage`() {
        // given: the poison bike / when-then: the dealer call throws so the external task fails → incident
        assertThatThrownBy { underTest.order(BikeId("BIKE-FAIL"), applicationId) }
            .isInstanceOf(BikeDealerAdapter.DealerUnavailableException::class.java)
    }

    @Test
    fun `requestCancellation reports an order of a stocked bike as cancellable`() {
        // given: an order of a regularly stocked bike
        val orderId = underTest.order(BikeId("BIKE-900"), applicationId)
        // when-then: the dealer allows its cancellation
        assertThat(underTest.requestCancellation(orderId)).isTrue()
    }

    @Test
    fun `requestCancellation refuses to cancel an order of the custom-build demo bike`() {
        // given: an order of the custom build
        val orderId = underTest.order(BikeId("BIKE-CUSTOM"), applicationId)
        // when-then: the dealer refuses its cancellation, so the return has to be clarified
        assertThat(underTest.requestCancellation(orderId)).isFalse()
    }

    @Test
    fun `bookCancellationCosts runs without error`() {
        // given: a placed order / when-then: booking the dealer's costs runs without error
        assertThatCode { underTest.bookCancellationCosts(OrderId("ORDER-900")) }.doesNotThrowAnyException()
    }
}
