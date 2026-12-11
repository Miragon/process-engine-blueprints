package io.miragon.blueprint.application.port.inbound;

import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;

public interface ActivateLeasingUseCase {

    void activate(ApplicationId id, OperationId operationId);
}
