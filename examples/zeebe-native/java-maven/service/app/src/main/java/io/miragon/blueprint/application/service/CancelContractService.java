package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.CancelContractUseCase;
import io.miragon.blueprint.application.port.outbound.ContractPort;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.ContractId;
import io.miragon.blueprint.domain.leasing.ContractNotIssuedException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import org.springframework.stereotype.Service;

@Service
public class CancelContractService implements CancelContractUseCase {

    private final LeasingApplicationRepository repository;
    private final ContractPort contract;

    public CancelContractService(LeasingApplicationRepository repository, ContractPort contract) {
        this.repository = repository;
        this.contract = contract;
    }

    @Override
    public void cancelContract(ApplicationId id) {
        LeasingApplication application = repository.findById(id)
                .orElseThrow(() -> new ApplicationNotFoundException(id));
        // Revoke the contract the contract system issued earlier (its id is recorded on the application).
        ContractId contractId = application.contractId();
        if (contractId == null) {
            throw new ContractNotIssuedException(id);
        }
        contract.revokeContract(contractId);
    }
}
