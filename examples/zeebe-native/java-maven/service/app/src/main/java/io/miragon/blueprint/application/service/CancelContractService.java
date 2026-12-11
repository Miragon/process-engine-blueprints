package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.CancelContractUseCase;
import io.miragon.blueprint.application.port.outbound.ContractPort;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.ContractId;
import io.miragon.blueprint.domain.leasing.ContractNotIssuedException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.operation.OperationId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CancelContractService implements CancelContractUseCase {

    private final LeasingApplicationRepository repository;
    private final ProcessedOperationRepository processedOperations;
    private final ContractPort contract;

    public CancelContractService(LeasingApplicationRepository repository, ContractPort contract, ProcessedOperationRepository processedOperations) {
        this.repository = repository;
        this.contract = contract;
        this.processedOperations = processedOperations;
    }

    @Override
    public void cancelContract(ApplicationId id, OperationId operationId) {
        if (processedOperations.exists(operationId)) {
            return;
        }
        LeasingApplication application = repository.findById(id)
                .orElseThrow(() -> new ApplicationNotFoundException(id));
        ContractId contractId = application.contractId();
        if (contractId == null) {
            throw new ContractNotIssuedException(id);
        }
        contract.revokeContract(contractId);
        processedOperations.save(operationId);
    }
}
