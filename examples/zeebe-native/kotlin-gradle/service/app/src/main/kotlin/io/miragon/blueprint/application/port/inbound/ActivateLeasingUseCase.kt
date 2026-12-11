package io.miragon.blueprint.application.port.inbound

import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId

interface ActivateLeasingUseCase {
    fun activate(id: ApplicationId, operationId: OperationId)
}
