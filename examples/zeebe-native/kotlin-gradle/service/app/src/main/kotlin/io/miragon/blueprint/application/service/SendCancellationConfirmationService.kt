package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.SendCancellationConfirmationUseCase
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.NotificationPort
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException
import io.miragon.blueprint.domain.operation.OperationId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Final step of the cancellation path: confirm to the customer AND move the application to CANCELLED,
 * so the read model reflects the terminal state (symmetric with the reject path). Without this the
 * process would end while the REST/UI status still read ORDERED.
 */
@Service
@Transactional
class SendCancellationConfirmationService(
    private val repository: LeasingApplicationRepository,
    private val notification: NotificationPort,
    private val processedOperations: ProcessedOperationRepository,
) : SendCancellationConfirmationUseCase {

    override fun sendCancellationConfirmation(id: ApplicationId, operationId: OperationId) {
        if (processedOperations.exists(operationId)) return
        val application = repository.findById(id) ?: throw ApplicationNotFoundException(id)
        notification.send("Your bike-leasing application has been cancelled", application)
        repository.save(application.cancel())
        processedOperations.save(operationId)
    }
}
