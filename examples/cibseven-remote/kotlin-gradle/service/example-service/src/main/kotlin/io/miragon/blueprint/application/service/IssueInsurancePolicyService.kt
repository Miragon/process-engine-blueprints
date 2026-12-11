package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.IssueInsurancePolicyUseCase
import io.miragon.blueprint.application.port.outbound.InsurancePort
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class IssueInsurancePolicyService(
    private val insurance: InsurancePort,
    private val processedOperations: ProcessedOperationRepository,
) : IssueInsurancePolicyUseCase {

    override fun issuePolicy(id: ApplicationId, operationId: OperationId) {
        if (processedOperations.exists(operationId)) return
        insurance.issuePolicy(id)
        processedOperations.save(operationId)
    }
}
