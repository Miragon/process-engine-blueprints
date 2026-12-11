package io.miragon.blueprint.application.port.inbound

import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId

interface RejectApplicationUseCase {
    fun reject(id: ApplicationId, operationId: OperationId)
}
