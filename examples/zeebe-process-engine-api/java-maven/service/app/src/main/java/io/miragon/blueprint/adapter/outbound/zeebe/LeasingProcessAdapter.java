package io.miragon.blueprint.adapter.outbound.zeebe;

import dev.bpmcrafters.processengineapi.CommonRestrictions;
import dev.bpmcrafters.processengineapi.task.TaskInformation;
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport;
import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessOutboxPublisher.EngineCommand;
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi;
import io.miragon.blueprint.adapter.process.Messages;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.namastack.outbox.Outbox;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Drives the Camunda 8 / Zeebe engine through a transactional outbox: every command is stored in the transaction
 * of the use case and sent by {@link LeasingProcessOutboxPublisher} after the commit. A use case that rolls back tells the
 * engine nothing, and a worker never reads data the use case has not committed yet. The application id is the outbox
 * key, so the commands of one application reach the engine in order.
 *
 * <p>Completing a user task needs its id, which only the engine knows: the adapter looks the task up in the
 * {@link UserTaskSupport} pool (fed by the adapter's user-task delivery) in the request, so a missing task still
 * answers the caller (→ 409), and stores the id in the command. The process-engine-api has no server-side task query.
 */
@Component
public class LeasingProcessAdapter implements LeasingProcess {

    private static final int TASK_LOOKUP_ATTEMPTS = 50;
    private static final long TASK_LOOKUP_INTERVAL_MS = 200L;

    private final Outbox outbox;
    private final UserTaskSupport userTaskSupport;

    public LeasingProcessAdapter(Outbox outbox, UserTaskSupport userTaskSupport) {
        this.outbox = outbox;
        this.userTaskSupport = userTaskSupport;
    }

    @Override
    public void submitRequest(LeasingApplication application) {
        String applicationId = application.id().value().toString();
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put(FlowNodes.StartEventLeasingRequestReceived.Variables.APPLICATION_ID.getValue(), applicationId);
        variables.put(FlowNodes.StartEventLeasingRequestReceived.Variables.BIKE_ID.getValue(), application.bikeId().value());
        variables.put(
                FlowNodes.StartEventLeasingRequestReceived.Variables.MONTHLY_NET_INCOME.getValue(),
                application.monthlyNetIncome());
        variables.put(FlowNodes.StartEventLeasingRequestReceived.Variables.AGE.getValue(), application.age());
        schedule(new EngineCommand.StartProcessByMessage(
                applicationId, Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.getValue(), variables));
    }

    @Override
    public void correlateContractSigned(ApplicationId id) {
        correlate(Messages.MIRAVELO_CONTRACT_SIGNED.getValue(), id);
    }

    @Override
    public void correlateHandoverReported(ApplicationId id) {
        correlate(Messages.MIRAVELO_HANDOVER_REPORTED.getValue(), id);
    }

    @Override
    public void correlateApplicationWithdrawn(ApplicationId id) {
        correlate(Messages.MIRAVELO_APPLICATION_WITHDRAWN.getValue(), id);
    }

    @Override
    public void completeAlternativeClarification(ApplicationId id, boolean alternativeFound, BikeId bikeId) {
        String taskId = awaitTaskId(id, FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID);
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.getValue(), alternativeFound);
        if (bikeId != null) {
            variables.put(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.getValue(), bikeId.value());
        }
        schedule(new EngineCommand.CompleteUserTask(id.value().toString(), taskId, variables));
    }

    @Override
    public void completeReturnClarification(ApplicationId id) {
        String taskId = awaitTaskId(id, CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID);
        schedule(new EngineCommand.CompleteUserTask(id.value().toString(), taskId, Map.of()));
    }

    private void correlate(String messageName, ApplicationId id) {
        schedule(new EngineCommand.CorrelateMessage(id.value().toString(), messageName));
    }

    private void schedule(EngineCommand command) {
        outbox.schedule(command, command.applicationId());
    }

    /**
     * Resolves the open {@code taskDefinitionKey} task id for {@code id} from the {@link UserTaskSupport}
     * pool, waiting briefly for the adapter's user-task delivery to hand it over. Fails with
     * {@link NoSuchElementException}, which the REST advice maps to a 409: the token is not at this task.
     */
    private String awaitTaskId(ApplicationId id, String taskDefinitionKey) {
        String applicationId = id.value().toString();
        String applicationIdKey = FlowNodes.StartEventLeasingRequestReceived.Variables.APPLICATION_ID.getValue();
        for (int attempt = 0; attempt < TASK_LOOKUP_ATTEMPTS; attempt++) {
            Optional<TaskInformation> task = userTaskSupport.getAllTasks().stream()
                    .filter(it -> taskDefinitionKey.equals(it.getMeta().get(CommonRestrictions.ACTIVITY_ID)))
                    .filter(it -> hasApplicationId(it, applicationIdKey, applicationId))
                    .findFirst();
            if (task.isPresent()) {
                return task.get().getTaskId();
            }
            try {
                Thread.sleep(TASK_LOOKUP_INTERVAL_MS);
            } catch (InterruptedException e) {
                // Keep the interrupt visible and fail with an unchecked exception, which also rolls back the
                // surrounding @Transactional use case; Spring's default rule would commit a checked one.
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for the '" + taskDefinitionKey + "' task", e);
            }
        }
        throw new NoSuchElementException(
                "No active '" + taskDefinitionKey + "' task for application " + applicationId);
    }

    /** Whether the pooled task's payload carries the application id; a failing payload lookup is no match. */
    private boolean hasApplicationId(TaskInformation task, String applicationIdKey, String applicationId) {
        try {
            return Objects.equals(userTaskSupport.getPayload(task.getTaskId()).get(applicationIdKey), applicationId);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
