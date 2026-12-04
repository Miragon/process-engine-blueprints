package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.SignContractUseCase;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SignContractService implements SignContractUseCase {

    private final LeasingProcess process;
    private final LeasingApplicationRepository repository;

    public SignContractService(LeasingProcess process, LeasingApplicationRepository repository) {
        this.process = process;
        this.repository = repository;
    }

    /** Looks the application up first, so an unknown id fails as such before the engine is asked. */
    @Override
    public void signContract(ApplicationId id) {
        repository.findById(id).orElseThrow(() -> new ApplicationNotFoundException(id));
        process.correlateContractSigned(id);
    }
}
