package io.miragon.blueprint.application.port.inbound;

import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;

public interface RejectApplicationUseCase {

    void reject(ApplicationId id, OperationId operationId);
}
