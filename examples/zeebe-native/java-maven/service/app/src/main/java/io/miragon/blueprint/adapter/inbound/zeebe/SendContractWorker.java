package io.miragon.blueprint.adapter.inbound.zeebe;

import io.camunda.client.annotation.JobWorker;
import io.camunda.client.annotation.Variable;
import io.camunda.client.api.response.ActivatedJob;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import io.miragon.blueprint.application.port.inbound.SendContractUseCase;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;
import org.springframework.stereotype.Component;

@Component
public class SendContractWorker {

    private final SendContractUseCase useCase;

    public SendContractWorker(SendContractUseCase useCase) {
        this.useCase = useCase;
    }

    @JobWorker(type = ServiceTasks.MIRAVELO_SEND_CONTRACT)
    public void handle(ActivatedJob job, @Variable String applicationId) {
        ApplicationId id = ApplicationId.of(applicationId);
        useCase.sendContract(id, OperationId.of(id, job.getElementId(), job.getElementInstanceKey()));
    }
}
