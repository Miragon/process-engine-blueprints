package io.miragon.blueprint.adapter.inbound.cibseven;

import io.miragon.blueprint.IdempotentOperationExecutor;
import io.miragon.blueprint.application.port.inbound.SendSignatureReminderUseCase;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.operation.OperationId;
import io.miragon.blueprint.adapter.process.ServiceTasks;
import org.cibseven.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.cibseven.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;

@Component
@ExternalTaskSubscription(topicName = ServiceTasks.BIKE_LEASING_SEND_REMINDER_MAIL)
public class SendReminderMailWorker extends BaseExternalTaskWorker {

    private final SendSignatureReminderUseCase useCase;

    private final IdempotentOperationExecutor operations;

    public SendReminderMailWorker(SendSignatureReminderUseCase useCase, IdempotentOperationExecutor operations) {
        this.useCase = useCase;
        this.operations = operations;
    }

    @Override
    public Outcome executeTask(ExternalTask externalTask) {
        ApplicationId id = ApplicationId.of(externalTask.getBusinessKey());
        operations.runOnce(OperationId.of(id, externalTask.getActivityInstanceId()), () -> useCase.sendSignatureReminder(id));
        return Outcome.completed();
    }
}
