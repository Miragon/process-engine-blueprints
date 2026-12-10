package io.miragon.blueprint.domain.leasing;

import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.bike.OrderId;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * Aggregate root of the bike-leasing domain. All state transitions return a copy, so an instance is
 * never mutated in place — the calling service persists the returned copy.
 *
 * <p>{@code orderId} and {@code contractId} may be {@code null} until the process produces them.
 */
public record LeasingApplication(
        ApplicationId id,
        CustomerName customerName,
        Email email,
        int age,
        double monthlyNetIncome,
        BikeId bikeId,
        LeasingStatus status,
        LocalDateTime createdAt,
        OrderId orderId,
        ContractId contractId) {

    /** Records the contract the contract system issued for this application. */
    public LeasingApplication withContract(ContractId contractId) {
        return new LeasingApplication(
                id, customerName, email, age, monthlyNetIncome, bikeId, status, createdAt, orderId, contractId);
    }

    /**
     * Checks that the customer can sign the contract: the process sends it and waits for the signature while
     * the application is RECEIVED. Signing changes no data of the application.
     */
    public void checkContractCanBeSigned() {
        if (status != LeasingStatus.RECEIVED) {
            throw new TransitionNotAllowedException(
                    "Application " + id + " cannot sign the contract in status " + status);
        }
        if (contractId == null) {
            throw new TransitionNotAllowedException(
                    "Application " + id + " cannot sign the contract before it is issued");
        }
    }

    /** Records the placed order on the application and moves it to ORDERED. */
    public LeasingApplication documentOrder(OrderId orderId) {
        return new LeasingApplication(
                id, customerName, email, age, monthlyNetIncome, bikeId, LeasingStatus.ORDERED, createdAt, orderId,
                contractId);
    }

    /** Records that the customer accepted a different bike after the requested one was unavailable. */
    public LeasingApplication selectAlternative(BikeId bikeId) {
        return new LeasingApplication(
                id, customerName, email, age, monthlyNetIncome, bikeId, status, createdAt, orderId, contractId);
    }

    /** Records that the ordered bike was handed to the customer, opening the withdrawal period. */
    public LeasingApplication reportHandover() {
        return moveTo(LeasingStatus.HANDED_OVER, Set.of(LeasingStatus.ORDERED));
    }

    /** Marks the leasing as live once the withdrawal period elapsed. */
    public LeasingApplication activate() {
        return withStatus(LeasingStatus.ACTIVE);
    }

    /**
     * Marks the application as withdrawn while the asynchronous cancellation runs. The customer can
     * withdraw until the withdrawal period ends, so not once the leasing is active or already closed.
     */
    public LeasingApplication withdraw() {
        return moveTo(
                LeasingStatus.WITHDRAWN,
                Set.of(LeasingStatus.RECEIVED, LeasingStatus.ORDERED, LeasingStatus.HANDED_OVER));
    }

    public LeasingApplication reject() {
        return withStatus(LeasingStatus.REJECTED);
    }

    public LeasingApplication cancel() {
        return withStatus(LeasingStatus.CANCELLED);
    }

    private LeasingApplication moveTo(LeasingStatus target, Set<LeasingStatus> allowedFrom) {
        if (!allowedFrom.contains(status)) {
            throw new TransitionNotAllowedException(id, status, target);
        }
        return withStatus(target);
    }

    private LeasingApplication withStatus(LeasingStatus status) {
        return new LeasingApplication(
                id, customerName, email, age, monthlyNetIncome, bikeId, status, createdAt, orderId, contractId);
    }

    public static LeasingApplication receive(
            ApplicationId id,
            CustomerName customerName,
            Email email,
            int age,
            double monthlyNetIncome,
            BikeId bikeId,
            LocalDateTime createdAt) {
        if (age <= 0) {
            throw new IllegalArgumentException("Age must be greater than zero");
        }
        if (monthlyNetIncome <= 0.0) {
            throw new IllegalArgumentException("Monthly net income must be greater than zero");
        }
        return new LeasingApplication(
                id, customerName, email, age, monthlyNetIncome, bikeId, LeasingStatus.RECEIVED, createdAt, null, null);
    }
}
