package io.miragon.blueprint.domain.operation;

import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;

/**
 * Identifies one execution of a process task by the activity instance of its external task. A redelivered external
 * task keeps its activity instance, while every new execution of the task, such as the re-order after an accepted
 * alternative bike, gets a new one. The application or order keeps the id readable in {@code processed_operations}.
 */
public record OperationId(String value) {

    public static OperationId of(ApplicationId applicationId, String activityInstanceId) {
        return new OperationId(applicationId.value() + "-" + activityInstanceId);
    }

    public static OperationId of(OrderId orderId, String activityInstanceId) {
        return new OperationId(orderId.value() + "-" + activityInstanceId);
    }
}
