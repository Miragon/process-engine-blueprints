package io.miragon.blueprint.adapter.inbound.operaton;

import io.miragon.blueprint.application.port.inbound.SendContractUseCase;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import org.operaton.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.operaton.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;

@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_SEND_CONTRACT)
public class SendContractWorker extends BaseExternalTaskWorker {

    private final SendContractUseCase useCase;

    public SendContractWorker(SendContractUseCase useCase) {
        this.useCase = useCase;
    }

    @Override
    protected Outcome executeTask(ExternalTask externalTask) {
        ApplicationId id = ApplicationId.of(externalTask.getBusinessKey());
        useCase.sendContract(id, OperationId.of(id, externalTask.getActivityInstanceId()));
        return Outcome.completed();
    }
}
