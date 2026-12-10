package io.miragon.blueprint.adapter.inbound.operaton;

import io.miragon.blueprint.IdempotentOperationExecutor;
import io.miragon.blueprint.application.port.inbound.CancelContractUseCase;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import org.operaton.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.operaton.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;

@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_CANCEL_CONTRACT)
public class CancelContractWorker extends BaseExternalTaskWorker {

    private final CancelContractUseCase useCase;

    private final IdempotentOperationExecutor operations;

    public CancelContractWorker(CancelContractUseCase useCase, IdempotentOperationExecutor operations) {
        this.useCase = useCase;
        this.operations = operations;
    }

    @Override
    protected Outcome executeTask(ExternalTask externalTask) {
        ApplicationId id = ApplicationId.of(externalTask.getBusinessKey());
        operations.runOnce(OperationId.of(id, externalTask.getActivityInstanceId()), () -> useCase.cancelContract(id));
        return Outcome.completed();
    }
}
