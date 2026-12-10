package io.miragon.blueprint.domain.leasing

import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.bike.OrderId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.LocalDateTime
import java.util.UUID

class LeasingApplicationTest {

    @Test
    fun `exposes the applicant's age and monthly net income`() {
        // given: an application built with a specific age and income
        val application = testLeasingApplication(age = 40, monthlyNetIncome = 4200.0)
        // then: both fields are exposed unchanged
        assertThat(application.age).isEqualTo(40)
        assertThat(application.monthlyNetIncome).isEqualTo(4200.0)
    }

    @Test
    fun `documentOrder attaches the order id and moves to ORDERED`() {
        // given: a received application
        val application = testLeasingApplication(status = LeasingStatus.RECEIVED)
        // when: a bike order is attached
        val ordered = application.documentOrder(OrderId("ORDER-1"))
        // then: the order id is set and the status is ORDERED
        assertThat(ordered).isEqualTo(application.copy(orderId = OrderId("ORDER-1"), status = LeasingStatus.ORDERED))
    }

    @Test
    fun `selectAlternative swaps in the newly chosen bike`() {
        // given: an application whose requested bike was unavailable
        val application = testLeasingApplication(bikeId = BikeId("BIKE-900"))
        // when: the customer accepts an alternative bike
        val updated = application.selectAlternative(BikeId("BIKE-ALT"))
        // then: the chosen bike is recorded
        assertThat(updated.bikeId).isEqualTo(BikeId("BIKE-ALT"))
    }

    @Test
    fun `withContract records the issued contract`() {
        // given: an application without a contract yet
        val application = testLeasingApplication()
        // when: the contract system issues a contract
        val updated = application.withContract(ContractId("CONTRACT-1"))
        // then: the contract id is recorded
        assertThat(updated.contractId).isEqualTo(ContractId("CONTRACT-1"))
    }

    @Test
    fun `checkContractCanBeSigned accepts an issued contract of a RECEIVED application`() {
        // given: a RECEIVED application whose contract was issued
        val application = testLeasingApplication(contractId = ContractId("CONTRACT-1"))
        // when / then: the contract can be signed
        assertThatCode { application.checkContractCanBeSigned() }.doesNotThrowAnyException()
    }

    @Test
    fun `checkContractCanBeSigned refuses a contract that was not issued`() {
        // given: a RECEIVED application without a contract
        val application = testLeasingApplication(contractId = null)
        // when / then: signing fails, as there is nothing to sign yet
        assertThatThrownBy { application.checkContractCanBeSigned() }
            .isInstanceOf(TransitionNotAllowedException::class.java)
            .hasMessage("Application ${application.id} cannot sign the contract before it is issued")
    }

    @ParameterizedTest
    @EnumSource(LeasingStatus::class, names = ["RECEIVED"], mode = EnumSource.Mode.EXCLUDE)
    fun `checkContractCanBeSigned refuses every status but RECEIVED`(status: LeasingStatus) {
        // given: an application with a contract that has moved past the signature
        val application = testLeasingApplication(status = status, contractId = ContractId("CONTRACT-1"))
        // when / then: signing fails with the status that does not allow it
        assertThatThrownBy { application.checkContractCanBeSigned() }
            .isInstanceOf(TransitionNotAllowedException::class.java)
            .hasMessage("Application ${application.id} cannot sign the contract in status $status")
    }

    @Test
    fun `reject changes the status to REJECTED`() {
        // given: a received application
        val application = testLeasingApplication()
        // when: it is rejected
        val rejected = application.reject()
        // then: the status is REJECTED
        assertThat(rejected.status).isEqualTo(LeasingStatus.REJECTED)
    }

    @ParameterizedTest
    @EnumSource(LeasingStatus::class, names = ["RECEIVED", "ORDERED", "HANDED_OVER"])
    fun `withdraw moves the application to WITHDRAWN until the withdrawal period ends`(status: LeasingStatus) {
        // given: an application that is still within the withdrawal period
        val application = testLeasingApplication(status = status)
        // when: the customer withdraws
        val withdrawn = application.withdraw()
        // then: only the status changes, to WITHDRAWN
        assertThat(withdrawn).isEqualTo(application.copy(status = LeasingStatus.WITHDRAWN))
    }

    @ParameterizedTest
    @EnumSource(LeasingStatus::class, names = ["ACTIVE", "WITHDRAWN", "REJECTED", "CANCELLED"])
    fun `withdraw is not allowed once the leasing is active or closed`(status: LeasingStatus) {
        // given: an application past the withdrawal period, or already withdrawn or closed
        val application = testLeasingApplication(status = status)
        // when / then: withdrawing fails with the status it cannot leave
        assertThatThrownBy { application.withdraw() }
            .isInstanceOf(TransitionNotAllowedException::class.java)
            .hasMessage("Application ${application.id} cannot move from $status to WITHDRAWN")
    }

    @Test
    fun `reportHandover moves the application to HANDED_OVER`() {
        // given: an ordered application
        val application = testLeasingApplication(status = LeasingStatus.ORDERED)
        // when: the handover is reported
        val handedOver = application.reportHandover()
        // then: only the status changes, to HANDED_OVER
        assertThat(handedOver).isEqualTo(application.copy(status = LeasingStatus.HANDED_OVER))
    }

    @ParameterizedTest
    @EnumSource(LeasingStatus::class, names = ["ORDERED"], mode = EnumSource.Mode.EXCLUDE)
    fun `reportHandover is only allowed for an ordered bike`(status: LeasingStatus) {
        // given: an application whose bike is not ordered, or that has moved on
        val application = testLeasingApplication(status = status)
        // when / then: reporting the handover fails with the status it cannot leave
        assertThatThrownBy { application.reportHandover() }
            .isInstanceOf(TransitionNotAllowedException::class.java)
            .hasMessage("Application ${application.id} cannot move from $status to HANDED_OVER")
    }

    @Test
    fun `activate moves the application to ACTIVE`() {
        // given: a handed-over application
        val application = testLeasingApplication(status = LeasingStatus.HANDED_OVER)
        // when: the leasing is activated
        val active = application.activate()
        // then: the status is ACTIVE
        assertThat(active.status).isEqualTo(LeasingStatus.ACTIVE)
    }

    @Test
    fun `receive rejects an application whose age is zero`() {
        // when / then: an age that is not a whole positive number is invalid input, not a credit decision
        assertThatThrownBy { receiveApplication(age = 0) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Age must be greater than zero")
    }

    @Test
    fun `receive rejects an application whose monthly net income is zero`() {
        // when / then: an application without income cannot be received
        assertThatThrownBy { receiveApplication(monthlyNetIncome = 0.0) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Monthly net income must be greater than zero")
    }

    @Test
    fun `receive accepts the smallest positive monthly net income as RECEIVED`() {
        // when: an application with a minimal income is received
        val application = receiveApplication(monthlyNetIncome = 0.01)
        // then: it starts its lifecycle as RECEIVED
        assertThat(application.status).isEqualTo(LeasingStatus.RECEIVED)
        assertThat(application.monthlyNetIncome).isEqualTo(0.01)
    }

    @Test
    fun `receive creates a RECEIVED application without order and contract`() {
        // given: the data of a freshly submitted leasing request
        val id = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
        val createdAt = LocalDateTime.of(2024, 1, 15, 10, 30, 0)
        // when: the application is received
        val received = LeasingApplication.receive(
            id = id,
            customerName = CustomerName("John Doe"),
            email = Email("john.doe@test.com"),
            age = 35,
            monthlyNetIncome = 3500.0,
            bikeId = BikeId("BIKE-900"),
            createdAt = createdAt,
        )
        // then: it is RECEIVED, carries the submitted data and has neither order nor contract yet
        assertThat(received).isEqualTo(
            LeasingApplication(
                id = id,
                customerName = CustomerName("John Doe"),
                email = Email("john.doe@test.com"),
                age = 35,
                monthlyNetIncome = 3500.0,
                bikeId = BikeId("BIKE-900"),
                status = LeasingStatus.RECEIVED,
                createdAt = createdAt,
                orderId = null,
                contractId = null,
            ),
        )
    }

    @Test
    fun `cancel moves the application to CANCELLED`() {
        // given: a withdrawn application
        val application = testLeasingApplication(status = LeasingStatus.WITHDRAWN)
        // when: the compensation has completed
        val cancelled = application.cancel()
        // then: the status is CANCELLED
        assertThat(cancelled).isEqualTo(application.copy(status = LeasingStatus.CANCELLED))
    }

    private fun receiveApplication(monthlyNetIncome: Double = 3500.0, age: Int = 35) =
        LeasingApplication.receive(
            id = ApplicationId.new(),
            customerName = CustomerName("John Doe"),
            email = Email("john.doe@test.com"),
            age = age,
            monthlyNetIncome = monthlyNetIncome,
            bikeId = BikeId("BIKE-900"),
            createdAt = LocalDateTime.parse("2024-01-15T10:30:00"),
        )
}
