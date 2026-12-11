package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.ActivateLeasingUseCase
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class ActivateLeasingService(
    private val repository: LeasingApplicationRepository,
    private val processedOperations: ProcessedOperationRepository,
) : ActivateLeasingUseCase {

    override fun activate(id: ApplicationId, operationId: OperationId) {
        if (processedOperations.exists(operationId)) return
        val application = repository.findById(id) ?: throw ApplicationNotFoundException(id)
        repository.save(application.activate())
        processedOperations.save(operationId)
    }
}
