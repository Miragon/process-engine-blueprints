package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.CancelContractUseCase
import io.miragon.blueprint.application.port.outbound.ContractPort
import io.miragon.blueprint.domain.leasing.ContractNotIssuedException
import io.miragon.blueprint.domain.leasing.LeasingApplication
import org.springframework.stereotype.Service

@Service
class CancelContractService(
    private val contract: ContractPort,
) : CancelContractUseCase {

    override fun cancelContract(application: LeasingApplication) {
        // Revoke the contract the contract system issued earlier (its id is recorded on the application).
        val contractId = application.contractId ?: throw ContractNotIssuedException(application.id)
        contract.revokeContract(contractId)
    }
}
