package io.miragon.blueprint.domain.leasing;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.bike.OrderId;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class LeasingApplicationTest {

    @Test
    @DisplayName("exposes the applicant's age and monthly net income")
    void exposesTheApplicantsAgeAndMonthlyNetIncome() {
        // given: an application built with a specific age and income
        LeasingApplication application = testLeasingApplication().age(40).monthlyNetIncome(4200.0).build();
        // then: both fields are exposed unchanged
        assertThat(application.age()).isEqualTo(40);
        assertThat(application.monthlyNetIncome()).isEqualTo(4200.0);
    }

    @Test
    @DisplayName("documentOrder attaches the order id and moves to ORDERED")
    void documentOrderAttachesTheOrderIdAndMovesToOrdered() {
        // given: a received application
        LeasingApplication application = testLeasingApplication().status(LeasingStatus.RECEIVED).build();
        // when: a bike order is attached
        LeasingApplication ordered = application.documentOrder(new OrderId("ORDER-1"));
        // then: the order id is set and the status is ORDERED
        assertThat(ordered).isEqualTo(
                testLeasingApplication().orderId(new OrderId("ORDER-1")).status(LeasingStatus.ORDERED).build());
    }

    @Test
    @DisplayName("selectAlternative swaps in the newly chosen bike")
    void selectAlternativeSwapsInTheNewlyChosenBike() {
        // given: an application whose requested bike was unavailable
        LeasingApplication application = testLeasingApplication().bikeId(new BikeId("BIKE-900")).build();
        // when: the customer accepts an alternative bike
        LeasingApplication updated = application.selectAlternative(new BikeId("BIKE-ALT"));
        // then: the chosen bike is recorded
        assertThat(updated.bikeId()).isEqualTo(new BikeId("BIKE-ALT"));
    }

    @Test
    @DisplayName("withContract records the issued contract")
    void withContractRecordsTheIssuedContract() {
        // given: an application without a contract yet
        LeasingApplication application = testLeasingApplication().build();
        // when: the contract system issues a contract
        LeasingApplication updated = application.withContract(new ContractId("CONTRACT-1"));
        // then: the contract id is recorded
        assertThat(updated.contractId()).isEqualTo(new ContractId("CONTRACT-1"));
    }

    @Test
    @DisplayName("checkContractCanBeSigned accepts an issued contract of a RECEIVED application")
    void checkContractCanBeSignedAcceptsAnIssuedContractOfAReceivedApplication() {
        // given: a RECEIVED application whose contract was issued
        LeasingApplication application = testLeasingApplication().contractId(new ContractId("CONTRACT-1")).build();
        // when / then: the contract can be signed
        assertThatCode(application::checkContractCanBeSigned).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("checkContractCanBeSigned refuses a contract that was not issued")
    void checkContractCanBeSignedRefusesAContractThatWasNotIssued() {
        // given: a RECEIVED application without a contract
        LeasingApplication application = testLeasingApplication().build();
        // when / then: signing fails, as there is nothing to sign yet
        assertThatThrownBy(application::checkContractCanBeSigned)
                .isInstanceOf(TransitionNotAllowedException.class)
                .hasMessage("Application " + application.id() + " cannot sign the contract before it is issued");
    }

    @ParameterizedTest
    @EnumSource(value = LeasingStatus.class, names = {"RECEIVED"}, mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("checkContractCanBeSigned refuses every status but RECEIVED")
    void checkContractCanBeSignedRefusesEveryStatusButReceived(LeasingStatus status) {
        // given: an application with a contract that has moved past the signature
        LeasingApplication application =
                testLeasingApplication().status(status).contractId(new ContractId("CONTRACT-1")).build();
        // when / then: signing fails with the status that does not allow it
        assertThatThrownBy(application::checkContractCanBeSigned)
                .isInstanceOf(TransitionNotAllowedException.class)
                .hasMessage("Application " + application.id() + " cannot sign the contract in status " + status);
    }

    @Test
    @DisplayName("reject changes the status to REJECTED")
    void rejectChangesTheStatusToRejected() {
        // given: a received application
        LeasingApplication application = testLeasingApplication().build();
        // when: it is rejected
        LeasingApplication rejected = application.reject();
        // then: the status is REJECTED
        assertThat(rejected.status()).isEqualTo(LeasingStatus.REJECTED);
    }

    @ParameterizedTest
    @EnumSource(value = LeasingStatus.class, names = {"RECEIVED", "ORDERED", "HANDED_OVER"})
    @DisplayName("withdraw moves the application to WITHDRAWN until the withdrawal period ends")
    void withdrawMovesTheApplicationToWithdrawnUntilTheWithdrawalPeriodEnds(LeasingStatus status) {
        // given: an application that is still within the withdrawal period
        LeasingApplication application = testLeasingApplication().status(status).build();
        // when: the customer withdraws
        LeasingApplication withdrawn = application.withdraw();
        // then: only the status changes, to WITHDRAWN
        assertThat(withdrawn).isEqualTo(testLeasingApplication().status(LeasingStatus.WITHDRAWN).build());
    }

    @ParameterizedTest
    @EnumSource(value = LeasingStatus.class, names = {"ACTIVE", "WITHDRAWN", "REJECTED", "CANCELLED"})
    @DisplayName("withdraw is not allowed once the leasing is active or closed")
    void withdrawIsNotAllowedOnceTheLeasingIsActiveOrClosed(LeasingStatus status) {
        // given: an application past the withdrawal period, or already withdrawn or closed
        LeasingApplication application = testLeasingApplication().status(status).build();
        // when / then: withdrawing fails with the status it cannot leave
        assertThatThrownBy(application::withdraw)
                .isInstanceOf(TransitionNotAllowedException.class)
                .hasMessage("Application " + application.id() + " cannot move from " + status + " to WITHDRAWN");
    }

    @Test
    @DisplayName("reportHandover moves the application to HANDED_OVER")
    void reportHandoverMovesTheApplicationToHandedOver() {
        // given: an ordered application
        LeasingApplication application = testLeasingApplication().status(LeasingStatus.ORDERED).build();
        // when: the handover is reported
        LeasingApplication handedOver = application.reportHandover();
        // then: only the status changes, to HANDED_OVER
        assertThat(handedOver).isEqualTo(testLeasingApplication().status(LeasingStatus.HANDED_OVER).build());
    }

    @ParameterizedTest
    @EnumSource(value = LeasingStatus.class, names = {"ORDERED"}, mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("reportHandover is only allowed for an ordered bike")
    void reportHandoverIsOnlyAllowedForAnOrderedBike(LeasingStatus status) {
        // given: an application whose bike is not ordered, or that has moved on
        LeasingApplication application = testLeasingApplication().status(status).build();
        // when / then: reporting the handover fails with the status it cannot leave
        assertThatThrownBy(application::reportHandover)
                .isInstanceOf(TransitionNotAllowedException.class)
                .hasMessage("Application " + application.id() + " cannot move from " + status + " to HANDED_OVER");
    }

    @Test
    @DisplayName("activate moves the application to ACTIVE")
    void activateMovesTheApplicationToActive() {
        // given: a handed-over application
        LeasingApplication application = testLeasingApplication().status(LeasingStatus.HANDED_OVER).build();
        // when: the leasing is activated
        LeasingApplication active = application.activate();
        // then: the status is ACTIVE
        assertThat(active.status()).isEqualTo(LeasingStatus.ACTIVE);
    }

    @Test
    @DisplayName("receive rejects an application whose age is zero")
    void receiveRejectsAnApplicationWhoseAgeIsZero() {
        // when / then: an age that is not a whole positive number is invalid input, not a credit decision
        assertThatThrownBy(() -> receiveApplication(0, 3500.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Age must be greater than zero");
    }

    @Test
    @DisplayName("receive rejects an application whose monthly net income is zero")
    void receiveRejectsAnApplicationWhoseMonthlyNetIncomeIsZero() {
        // when / then: an application without income cannot be received
        assertThatThrownBy(() -> receiveApplication(0.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Monthly net income must be greater than zero");
    }

    @Test
    @DisplayName("receive accepts the smallest positive monthly net income as RECEIVED")
    void receiveAcceptsTheSmallestPositiveMonthlyNetIncomeAsReceived() {
        // when: an application with a minimal income is received
        LeasingApplication application = receiveApplication(0.01);
        // then: it starts its lifecycle as RECEIVED
        assertThat(application.status()).isEqualTo(LeasingStatus.RECEIVED);
        assertThat(application.monthlyNetIncome()).isEqualTo(0.01);
    }

    @Test
    @DisplayName("receive creates a RECEIVED application without order and contract")
    void receiveCreatesAReceivedApplicationWithoutOrderAndContract() {
        // given: the data of a freshly submitted leasing request
        ApplicationId id = new ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));
        LocalDateTime createdAt = LocalDateTime.of(2024, 1, 15, 10, 30, 0);
        // when: the application is received
        LeasingApplication received = LeasingApplication.receive(
                id,
                new CustomerName("John Doe"),
                new Email("john.doe@test.com"),
                35,
                3500.0,
                new BikeId("BIKE-900"),
                createdAt);
        // then: it is RECEIVED, carries the submitted data and has neither order nor contract yet
        assertThat(received).isEqualTo(testLeasingApplication().id(id).createdAt(createdAt).build());
    }

    @Test
    @DisplayName("cancel moves the application to CANCELLED")
    void cancelMovesTheApplicationToCancelled() {
        // given: a withdrawn application
        LeasingApplication application = testLeasingApplication().status(LeasingStatus.WITHDRAWN).build();
        // when: the compensation has completed
        LeasingApplication cancelled = application.cancel();
        // then: the status is CANCELLED
        assertThat(cancelled).isEqualTo(testLeasingApplication().status(LeasingStatus.CANCELLED).build());
    }

    private LeasingApplication receiveApplication(double monthlyNetIncome) {
        return receiveApplication(35, monthlyNetIncome);
    }

    private LeasingApplication receiveApplication(int age, double monthlyNetIncome) {
        return LeasingApplication.receive(
                ApplicationId.newId(),
                new CustomerName("John Doe"),
                new Email("john.doe@test.com"),
                age,
                monthlyNetIncome,
                new BikeId("BIKE-900"),
                LocalDateTime.parse("2024-01-15T10:30:00"));
    }
}
