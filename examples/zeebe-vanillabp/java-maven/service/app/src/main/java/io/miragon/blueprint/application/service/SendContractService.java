package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.SendContractUseCase;
import io.miragon.blueprint.application.port.outbound.ContractPort;
import io.miragon.blueprint.application.port.outbound.NotificationPort;
import io.miragon.blueprint.domain.leasing.ContractId;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class SendContractService implements SendContractUseCase {

    private static final Logger log = LoggerFactory.getLogger(SendContractService.class);

    private final ContractPort contract;
    private final NotificationPort notification;

    public SendContractService(
            ContractPort contract,
            NotificationPort notification) {
        this.contract = contract;
        this.notification = notification;
    }

    @Override
    public LeasingApplication sendContract(LeasingApplication application) {
        if (application.contractId() != null) {
            log.info("Contract for application {} is already sent as {}; skipping the repeated job",
                    application.id(), application.contractId().value());
            return application;
        }
        ContractId contractId = contract.issueContract(application.id());
        notification.send("Please review and sign your leasing contract", application);
        return application.withContract(contractId);
    }
}
