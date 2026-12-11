package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.SendSignatureReminderUseCase;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.NotificationPort;
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.operation.OperationId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SendSignatureReminderService implements SendSignatureReminderUseCase {

    private final LeasingApplicationRepository repository;
    private final ProcessedOperationRepository processedOperations;
    private final NotificationPort notification;

    public SendSignatureReminderService(LeasingApplicationRepository repository, NotificationPort notification, ProcessedOperationRepository processedOperations) {
        this.repository = repository;
        this.notification = notification;
        this.processedOperations = processedOperations;
    }

    @Override
    public void sendSignatureReminder(ApplicationId id, OperationId operationId) {
        if (processedOperations.exists(operationId)) {
            return;
        }
        LeasingApplication application = repository.findById(id)
                .orElseThrow(() -> new ApplicationNotFoundException(id));
        notification.send("Reminder: your leasing contract is still awaiting signature", application);
        processedOperations.save(operationId);
    }
}
