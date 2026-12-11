package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.IssueInsurancePolicyUseCase;
import io.miragon.blueprint.application.port.outbound.InsurancePort;
import io.miragon.blueprint.application.port.outbound.ProcessedOperationRepository;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class IssueInsurancePolicyService implements IssueInsurancePolicyUseCase {

    private final InsurancePort insurance;
    private final ProcessedOperationRepository processedOperations;

    public IssueInsurancePolicyService(InsurancePort insurance, ProcessedOperationRepository processedOperations) {
        this.insurance = insurance;
        this.processedOperations = processedOperations;
    }

    @Override
    public void issuePolicy(ApplicationId id, OperationId operationId) {
        if (processedOperations.exists(operationId)) {
            return;
        }
        insurance.issuePolicy(id);
        processedOperations.save(operationId);
    }
}
