package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.RejectApplicationUseCase
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.NotificationPort
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class RejectApplicationService(
    private val repository: LeasingApplicationRepository,
    private val notification: NotificationPort,
    private val processedOperations: ProcessedOperationRepository,
) : RejectApplicationUseCase {

    override fun reject(id: ApplicationId, operationId: OperationId) {
        if (processedOperations.exists(operationId)) return
        val application = repository.findById(id) ?: throw ApplicationNotFoundException(id)
        notification.send("Your bike-leasing application was rejected", application)
        repository.save(application.reject())
        processedOperations.save(operationId)
    }
}
