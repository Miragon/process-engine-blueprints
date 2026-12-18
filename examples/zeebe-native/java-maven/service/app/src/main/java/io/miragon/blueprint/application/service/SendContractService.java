package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.SendContractUseCase;
import io.miragon.blueprint.application.port.outbound.ContractPort;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.NotificationPort;
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.ContractId;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.operation.OperationId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SendContractService implements SendContractUseCase {

    private final LeasingApplicationRepository repository;
    private final ContractPort contract;
    private final NotificationPort notification;
    private final ProcessedOperationRepository processedOperations;

    public SendContractService(
            LeasingApplicationRepository repository,
            ContractPort contract,
            NotificationPort notification,
            ProcessedOperationRepository processedOperations) {
        this.repository = repository;
        this.contract = contract;
        this.notification = notification;
        this.processedOperations = processedOperations;
    }

    /**
     * Issues the contract and asks the customer to sign it, unless the application already carries a
     * contract: the engine delivers a job at least once, so a repeated delivery issues no second one.
     */
    @Override
    public void sendContract(ApplicationId id, OperationId operationId) {
        if (processedOperations.exists(operationId)) {
            return;
        }
        LeasingApplication application = repository.findById(id)
                .orElseThrow(() -> new ApplicationNotFoundException(id));
        if (application.contractId() == null) {
            issueAndSendContract(application, operationId);
        }
    }

    private void issueAndSendContract(LeasingApplication application, OperationId operationId) {
        ContractId contractId = contract.issueContract(application.id());
        repository.save(application.withContract(contractId));
        notification.send("Please review and sign your leasing contract", application);
        processedOperations.save(operationId);
    }
}
