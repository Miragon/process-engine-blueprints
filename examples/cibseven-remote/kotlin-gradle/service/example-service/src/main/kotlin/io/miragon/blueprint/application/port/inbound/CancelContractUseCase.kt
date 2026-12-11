package io.miragon.blueprint.application.port.inbound

import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId

/** Compensation: revokes a contract that was already sent. */
fun interface CancelContractUseCase {
    fun cancelContract(id: ApplicationId, operationId: OperationId)
}
