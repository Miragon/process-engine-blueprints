package io.miragon.blueprint.domain.operation

import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId

/**
 * Identifies one execution of a process task. A redelivered job keeps its element instance key, while every new
 * execution of the task, such as each reminder of a recurring timer, gets a new one. The application or order and
 * the element id keep the key readable in `processed_operations`.
 */
data class OperationId(val value: String) {

    companion object {
        fun of(applicationId: ApplicationId, elementId: String, elementInstanceKey: Long) =
            OperationId("${applicationId.value}-$elementId-$elementInstanceKey")

        fun of(orderId: OrderId, elementId: String, elementInstanceKey: Long) =
            OperationId("${orderId.value}-$elementId-$elementInstanceKey")
    }
}
