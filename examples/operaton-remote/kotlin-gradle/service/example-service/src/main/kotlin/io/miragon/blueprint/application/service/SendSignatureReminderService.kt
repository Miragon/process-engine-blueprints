package io.miragon.blueprint.application.service

import io.miragon.blueprint.application.port.inbound.SendSignatureReminderUseCase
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
class SendSignatureReminderService(
    private val repository: LeasingApplicationRepository,
    private val notification: NotificationPort,
    private val processedOperations: ProcessedOperationRepository,
) : SendSignatureReminderUseCase {

    override fun sendSignatureReminder(id: ApplicationId, operationId: OperationId) {
        if (processedOperations.exists(operationId)) return
        val application = repository.findById(id) ?: throw ApplicationNotFoundException(id)
        notification.send("Reminder: your leasing contract is still awaiting signature", application)
        processedOperations.save(operationId)
    }
}
