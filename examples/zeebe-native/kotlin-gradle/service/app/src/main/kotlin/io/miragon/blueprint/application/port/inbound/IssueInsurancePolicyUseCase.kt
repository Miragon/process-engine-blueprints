package io.miragon.blueprint.application.port.inbound

import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId

/** Binds the insurance policy that accompanies the leasing contract. */
fun interface IssueInsurancePolicyUseCase {
    fun issuePolicy(id: ApplicationId, operationId: OperationId)
}
