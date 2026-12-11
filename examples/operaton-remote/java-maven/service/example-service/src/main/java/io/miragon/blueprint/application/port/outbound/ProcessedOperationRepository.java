package io.miragon.blueprint.application.port.outbound;

import io.miragon.blueprint.domain.operation.OperationId;

/** The operations an external-task worker has carried out, so a redelivered task does not repeat its work. */
public interface ProcessedOperationRepository {

    boolean exists(OperationId operationId);

    void save(OperationId operationId);
}
