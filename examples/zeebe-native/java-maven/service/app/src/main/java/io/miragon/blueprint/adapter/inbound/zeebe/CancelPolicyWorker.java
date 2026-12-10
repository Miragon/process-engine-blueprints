package io.miragon.blueprint.adapter.inbound.zeebe;

import io.camunda.client.annotation.JobWorker;
import io.camunda.client.annotation.Variable;
import io.camunda.client.api.response.ActivatedJob;
import io.miragon.blueprint.IdempotentOperationExecutor;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import io.miragon.blueprint.application.port.inbound.CancelInsurancePolicyUseCase;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;
import org.springframework.stereotype.Component;

@Component
public class CancelPolicyWorker {

    private final CancelInsurancePolicyUseCase useCase;

    private final IdempotentOperationExecutor operations;

    public CancelPolicyWorker(CancelInsurancePolicyUseCase useCase, IdempotentOperationExecutor operations) {
        this.useCase = useCase;
        this.operations = operations;
    }

    @JobWorker(type = ServiceTasks.MIRAVELO_CANCEL_POLICY)
    public void handle(ActivatedJob job, @Variable String applicationId) {
        ApplicationId id = ApplicationId.of(applicationId);
        operations.runOnce(OperationId.of(id, job.getElementId(), job.getElementInstanceKey()), () -> useCase.cancelPolicy(id));
    }
}
