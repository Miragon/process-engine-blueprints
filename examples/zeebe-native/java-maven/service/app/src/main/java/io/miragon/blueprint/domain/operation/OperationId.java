package io.miragon.blueprint.domain.operation;

import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;

/**
 * Identifies one execution of a process task. A redelivered job keeps its element instance key, while every new
 * execution of the task, such as each reminder of a recurring timer, gets a new one. The application or order and
 * the element id keep the key readable in {@code processed_operations}.
 */
public record OperationId(String value) {

    public static OperationId of(ApplicationId applicationId, String elementId, long elementInstanceKey) {
        return new OperationId(applicationId.value() + "-" + elementId + "-" + elementInstanceKey);
    }

    public static OperationId of(OrderId orderId, String elementId, long elementInstanceKey) {
        return new OperationId(orderId.value() + "-" + elementId + "-" + elementInstanceKey);
    }
}
