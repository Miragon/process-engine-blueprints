package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.SendContractUseCase
import io.miragon.blueprint.application.port.outbound.ContractPort
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.NotificationPort
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class SendContractService(
    private val repository: LeasingApplicationRepository,
    private val contract: ContractPort,
    private val notification: NotificationPort,
    private val processedOperations: ProcessedOperationRepository,
) : SendContractUseCase {

    /**
     * Issues the contract and asks the customer to sign it, unless the application already carries a
     * contract: the engine delivers a job at least once, so a repeated delivery issues no second one.
     */
    override fun sendContract(id: ApplicationId, operationId: OperationId) {
        if (processedOperations.exists(operationId)) return
        val application = repository.findById(id) ?: throw ApplicationNotFoundException(id)
        if (application.contractId == null) issueAndSendContract(application, operationId)
    }

    private fun issueAndSendContract(application: LeasingApplication, operationId: OperationId) {
        val contractId = contract.issueContract(application.id)
        repository.save(application.withContract(contractId))
        notification.send("Please review and sign your leasing contract", application)
        processedOperations.save(operationId)
    }
}
