package io.miragon.blueprint.domain.leasing

import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.bike.OrderId
import java.time.LocalDateTime

/**
 * Aggregate root of the bike-leasing domain. All state transitions return a copy, so an instance is
 * never mutated in place — the calling service persists the returned copy.
 */
data class LeasingApplication(
    val id: ApplicationId,
    val customerName: CustomerName,
    val email: Email,
    val age: Int,
    val monthlyNetIncome: Double,
    val bikeId: BikeId,
    val status: LeasingStatus,
    val createdAt: LocalDateTime,
    val orderId: OrderId? = null,
    val contractId: ContractId? = null,
) {

    /** Records the contract the contract system issued for this application. */
    fun withContract(contractId: ContractId): LeasingApplication =
        copy(contractId = contractId)

    /**
     * Checks that the customer can sign the contract: the process sends it and waits for the signature while
     * the application is RECEIVED. Signing changes no data of the application.
     */
    fun checkContractCanBeSigned() {
        if (status != LeasingStatus.RECEIVED) {
            throw TransitionNotAllowedException("Application $id cannot sign the contract in status $status")
        }
        if (contractId == null) {
            throw TransitionNotAllowedException("Application $id cannot sign the contract before it is issued")
        }
    }

    /** Records the placed order on the application and moves it to ORDERED. */
    fun documentOrder(orderId: OrderId): LeasingApplication =
        copy(orderId = orderId, status = LeasingStatus.ORDERED)

    /** Records that the customer accepted a different bike after the requested one was unavailable. */
    fun selectAlternative(bikeId: BikeId): LeasingApplication =
        copy(bikeId = bikeId)

    /** Records that the ordered bike was handed to the customer, opening the withdrawal period. */
    fun reportHandover(): LeasingApplication =
        moveTo(LeasingStatus.HANDED_OVER, allowedFrom = setOf(LeasingStatus.ORDERED))

    /** Marks the leasing as live once the withdrawal period elapsed. */
    fun activate(): LeasingApplication = copy(status = LeasingStatus.ACTIVE)

    /**
     * Marks the application as withdrawn while the asynchronous cancellation runs. The customer can
     * withdraw until the withdrawal period ends, so not once the leasing is active or already closed.
     */
    fun withdraw(): LeasingApplication = moveTo(
        LeasingStatus.WITHDRAWN,
        allowedFrom = setOf(LeasingStatus.RECEIVED, LeasingStatus.ORDERED, LeasingStatus.HANDED_OVER),
    )

    fun reject(): LeasingApplication = copy(status = LeasingStatus.REJECTED)

    fun cancel(): LeasingApplication = copy(status = LeasingStatus.CANCELLED)

    private fun moveTo(target: LeasingStatus, allowedFrom: Set<LeasingStatus>): LeasingApplication {
        if (status !in allowedFrom) throw TransitionNotAllowedException(id, status, target)
        return copy(status = target)
    }

    companion object {
        fun receive(
            id: ApplicationId,
            customerName: CustomerName,
            email: Email,
            age: Int,
            monthlyNetIncome: Double,
            bikeId: BikeId,
            createdAt: LocalDateTime,
        ): LeasingApplication {
            require(age > 0) { "Age must be greater than zero" }
            require(monthlyNetIncome > 0.0) { "Monthly net income must be greater than zero" }
            return LeasingApplication(
                id = id,
                customerName = customerName,
                email = email,
                age = age,
                monthlyNetIncome = monthlyNetIncome,
                bikeId = bikeId,
                status = LeasingStatus.RECEIVED,
                createdAt = createdAt,
            )
        }
    }
}
