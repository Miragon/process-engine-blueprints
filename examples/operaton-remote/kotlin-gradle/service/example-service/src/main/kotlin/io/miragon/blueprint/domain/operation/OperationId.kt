package io.miragon.blueprint.domain.operation

import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId

/**
 * Identifies one execution of a process task by the activity instance of its external task. A redelivered external
 * task keeps its activity instance, while every new execution of the task, such as the re-order after an accepted
 * alternative bike, gets a new one. The application or order keeps the id readable in `processed_operations`.
 */
data class OperationId(val value: String) {

    companion object {
        fun of(applicationId: ApplicationId, activityInstanceId: String) =
            OperationId("${applicationId.value}-$activityInstanceId")

        fun of(orderId: OrderId, activityInstanceId: String) = OperationId("${orderId.value}-$activityInstanceId")
    }
}
