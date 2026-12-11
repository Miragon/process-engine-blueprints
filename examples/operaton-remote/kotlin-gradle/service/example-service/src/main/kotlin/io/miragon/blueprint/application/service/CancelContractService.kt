package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.CancelContractUseCase
import io.miragon.blueprint.application.port.outbound.ContractPort
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.leasing.ContractNotIssuedException
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class CancelContractService(
    private val repository: LeasingApplicationRepository,
    private val contract: ContractPort,
    private val processedOperations: ProcessedOperationRepository,
) : CancelContractUseCase {

    override fun cancelContract(id: ApplicationId, operationId: OperationId) {
        if (processedOperations.exists(operationId)) return
        val application = repository.findById(id) ?: throw ApplicationNotFoundException(id)
        val contractId = application.contractId ?: throw ContractNotIssuedException(id)
        contract.revokeContract(contractId)
        processedOperations.save(operationId)
    }
}
