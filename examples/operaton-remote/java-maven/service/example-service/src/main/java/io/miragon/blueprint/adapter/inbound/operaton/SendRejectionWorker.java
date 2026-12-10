package io.miragon.blueprint.adapter.inbound.operaton;

import io.miragon.blueprint.IdempotentOperationExecutor;
import io.miragon.blueprint.application.port.inbound.RejectApplicationUseCase;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import org.operaton.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.operaton.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;

@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_SEND_REJECTION)
public class SendRejectionWorker extends BaseExternalTaskWorker {

    private final RejectApplicationUseCase useCase;

    private final IdempotentOperationExecutor operations;

    public SendRejectionWorker(RejectApplicationUseCase useCase, IdempotentOperationExecutor operations) {
        this.useCase = useCase;
        this.operations = operations;
    }

    @Override
    protected Outcome executeTask(ExternalTask externalTask) {
        ApplicationId id = ApplicationId.of(externalTask.getBusinessKey());
        operations.runOnce(OperationId.of(id, externalTask.getActivityInstanceId()), () -> useCase.reject(id));
        return Outcome.completed();
    }
}
