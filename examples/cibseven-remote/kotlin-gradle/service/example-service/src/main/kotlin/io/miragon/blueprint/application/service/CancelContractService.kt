package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.CancelContractUseCase
import io.miragon.blueprint.application.port.outbound.ContractPort
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.leasing.ContractNotIssuedException
import org.springframework.stereotype.Service

@Service
class CancelContractService(
    private val repository: LeasingApplicationRepository,
    private val contract: ContractPort,
) : CancelContractUseCase {

    override fun cancelContract(id: ApplicationId) {
        val application = repository.findById(id) ?: throw ApplicationNotFoundException(id)
        // Revoke the contract the contract system issued earlier (its id is recorded on the application).
        val contractId = application.contractId ?: throw ContractNotIssuedException(id)
        contract.revokeContract(contractId)
    }
}
