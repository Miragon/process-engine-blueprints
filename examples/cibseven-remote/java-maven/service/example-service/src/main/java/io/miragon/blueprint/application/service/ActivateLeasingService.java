package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.ActivateLeasingUseCase;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.operation.OperationId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ActivateLeasingService implements ActivateLeasingUseCase {

    private final LeasingApplicationRepository repository;
    private final ProcessedOperationRepository processedOperations;

    public ActivateLeasingService(LeasingApplicationRepository repository, ProcessedOperationRepository processedOperations) {
        this.repository = repository;
        this.processedOperations = processedOperations;
    }

    @Override
    public void activate(ApplicationId id, OperationId operationId) {
        if (processedOperations.exists(operationId)) {
            return;
        }
        LeasingApplication application = repository.findById(id)
                .orElseThrow(() -> new ApplicationNotFoundException(id));
        repository.save(application.activate());
        processedOperations.save(operationId);
    }
}
