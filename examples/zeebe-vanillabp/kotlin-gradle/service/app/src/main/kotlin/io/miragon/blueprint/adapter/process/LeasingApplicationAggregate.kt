package io.miragon.blueprint.adapter.process

import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ContractId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.vanillabp.spi.service.NoSyncWithBPMS
import io.vanillabp.spi.service.SyncWithBPMS
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import org.hibernate.annotations.DynamicUpdate
import java.time.LocalDateTime

/**
 * The leasing application as VanillaBP's workflow aggregate: the row the workflow tasks and the persistence share.
 *
 * **What the engine sees.** VanillaBP hands the BPMS the readable properties of the aggregate at every sync point (the
 * start, the end of each task, a message, a user task completion). Nothing is shared by default here: the class is
 * [NoSyncWithBPMS], and the properties the models read are named with [SyncWithBPMS]. They are the DMN inputs `age` and
 * `monthlyNetIncome` and the two gateway decisions `alternativeFound` and `cancellationPossible`; the id always travels as
 * the technical key. Customer name, e-mail, bike, order, contract and status never leave the service. The types of the four
 * values also have to be declared in `application.yaml` (`declared-aggregate-values`), because only booleans and text
 * travel unasked.
 *
 * **Concurrent branches.** The model can run tasks next to each other on this row. No two of them write the same
 * attribute, and [DynamicUpdate] writes only the columns a transaction changed, so branches which touch different
 * attributes do not overwrite each other (ADR-0016 has the review and the way out with a version attribute).
 */
@Entity(name = "leasing_application")
@DynamicUpdate
@NoSyncWithBPMS
class LeasingApplicationAggregate(

    @Id
    @Column(name = "application_id", nullable = false)
    val applicationId: String,

    @Column(name = "customer_name", nullable = false)
    val customerName: String,

    @Column(name = "email", nullable = false)
    val email: String,

    @Column(name = "age", nullable = false)
    @get:SyncWithBPMS
    val age: Int,

    @Column(name = "monthly_net_income", nullable = false)
    @get:SyncWithBPMS
    val monthlyNetIncome: Double,

    @Column(name = "bike_id", nullable = false)
    var bikeId: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    var status: LeasingStatus,

    @Column(name = "order_id")
    var orderId: String? = null,

    @Column(name = "contract_id")
    var contractId: String? = null,

    @Column(name = "created_at", nullable = false, updatable = false)
    val createdAt: LocalDateTime,

    @Column(name = "clarify_alternative_task_id")
    var clarifyAlternativeTaskId: String? = null,

    @Column(name = "clarification_requested_at")
    var clarificationRequestedAt: LocalDateTime? = null,

    @Column(name = "clarify_return_task_id")
    var clarifyReturnTaskId: String? = null,

    @Column(name = "alternative_found")
    @get:SyncWithBPMS
    var alternativeFound: Boolean? = null,

    @Column(name = "cancellation_possible")
    @get:SyncWithBPMS
    var cancellationPossible: Boolean? = null,
) {

    fun toDomain(): LeasingApplication =
        LeasingApplication(
            id = ApplicationId.of(applicationId),
            customerName = CustomerName(customerName),
            email = Email(email),
            age = age,
            monthlyNetIncome = monthlyNetIncome,
            bikeId = BikeId(bikeId),
            status = status,
            createdAt = createdAt,
            orderId = orderId?.let { OrderId(it) },
            contractId = contractId?.let { ContractId(it) },
        )

    fun adopt(application: LeasingApplication) {
        require(application.id.value.toString() == applicationId) {
            "Application ${application.id.value} does not belong to workflow aggregate $applicationId"
        }
        bikeId = application.bikeId.value
        status = application.status
        orderId = application.orderId?.value
        contractId = application.contractId?.value
    }

    fun placedOrderId(): OrderId =
        OrderId(checkNotNull(orderId) { "No bike order placed for application $applicationId" })

    fun clarificationRequested(taskId: String, requestedAt: LocalDateTime) {
        clarifyAlternativeTaskId = taskId
        clarificationRequestedAt = requestedAt
        alternativeFound = null
    }

    fun clarificationCancelled() {
        clarifyAlternativeTaskId = null
        clarificationRequestedAt = null
    }

    fun resolveClarification(alternativeFound: Boolean): String {
        val taskId = clarifyAlternativeTaskId
            ?: throw NoSuchElementException("No open alternative clarification for application $applicationId")
        this.alternativeFound = alternativeFound
        clarifyAlternativeTaskId = null
        clarificationRequestedAt = null
        return taskId
    }

    fun returnClarificationRequested(taskId: String) {
        clarifyReturnTaskId = taskId
    }

    fun returnClarificationCancelled() {
        clarifyReturnTaskId = null
    }

    fun resolveReturnClarification(): String {
        val taskId = clarifyReturnTaskId
            ?: throw NoSuchElementException("No open return clarification for application $applicationId")
        clarifyReturnTaskId = null
        return taskId
    }

    companion object {

        fun of(application: LeasingApplication): LeasingApplicationAggregate =
            LeasingApplicationAggregate(
                applicationId = application.id.value.toString(),
                customerName = application.customerName.value,
                email = application.email.value,
                age = application.age,
                monthlyNetIncome = application.monthlyNetIncome,
                bikeId = application.bikeId.value,
                status = application.status,
                orderId = application.orderId?.value,
                contractId = application.contractId?.value,
                createdAt = application.createdAt,
            )
    }
}
