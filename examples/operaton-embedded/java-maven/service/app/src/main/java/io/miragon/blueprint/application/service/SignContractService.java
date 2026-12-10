package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.SignContractUseCase;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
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

    /**
     * Looks the application up and checks that its contract can be signed first, so an unknown id or a status
     * without a contract to sign fails before the engine is asked.
     */
    @Override
    public void signContract(ApplicationId id) {
        LeasingApplication application = repository.findById(id).orElseThrow(() -> new ApplicationNotFoundException(id));
        application.checkContractCanBeSigned();
        process.correlateContractSigned(id);
    }
}
