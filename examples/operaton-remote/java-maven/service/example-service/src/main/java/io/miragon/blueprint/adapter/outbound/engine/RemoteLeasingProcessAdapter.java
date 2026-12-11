package io.miragon.blueprint.adapter.outbound.engine;

import static io.miragon.blueprint.adapter.outbound.engine.EngineErrorMapper.translatingErrors;

import io.miragon.blueprint.adapter.outbound.engine.LeasingProcessOutboxPublisher.EngineCommand;
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi;
import io.miragon.blueprint.adapter.process.Messages;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.namastack.outbox.Outbox;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import org.operaton.rest.client.api.TaskApi;
import org.operaton.rest.client.model.TaskQueryDto;
import org.operaton.rest.client.model.TaskWithAttachmentAndCommentDto;
import org.springframework.stereotype.Component;

/**
 * Drives the remote engine through a transactional outbox: every command is stored in the transaction of the use
 * case and sent by {@link LeasingProcessOutboxPublisher} after the commit. A use case that rolls back tells the engine
 * nothing, and an external-task worker never reads data the use case has not committed yet. The application id is
 * the outbox key, so the commands of one application reach the engine in order.
 *
 * <p>Completing a user task needs its id, which only the engine knows: the adapter looks the task up in the request,
 * so a missing task still answers the caller (→ 409), and stores the id in the command.
 */
@Component
public class RemoteLeasingProcessAdapter implements LeasingProcess {

    private final Outbox outbox;
    private final TaskApi taskApi;

    public RemoteLeasingProcessAdapter(Outbox outbox, TaskApi taskApi) {
        this.outbox = outbox;
        this.taskApi = taskApi;
    }

    @Override
    public void submitRequest(LeasingApplication application) {
        String applicationId = application.id().value().toString();
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put(FlowNodes.StartEventLeasingRequestReceived.Variables.APPLICATION_ID.getValue(), applicationId);
        variables.put(FlowNodes.StartEventLeasingRequestReceived.Variables.BIKE_ID.getValue(), application.bikeId().value());
        variables.put(FlowNodes.StartEventLeasingRequestReceived.Variables.MONTHLY_NET_INCOME.getValue(),
                application.monthlyNetIncome());
        variables.put(FlowNodes.StartEventLeasingRequestReceived.Variables.AGE.getValue(), application.age());
        schedule(new EngineCommand.StartProcessByMessage(
                applicationId, Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.getValue(), variables));
    }

    @Override
    public void correlateContractSigned(ApplicationId id) {
        correlate(id, Messages.MIRAVELO_CONTRACT_SIGNED.getValue());
    }

    @Override
    public void correlateHandoverReported(ApplicationId id) {
        correlate(id, Messages.MIRAVELO_HANDOVER_REPORTED.getValue());
    }

    @Override
    public void correlateApplicationWithdrawn(ApplicationId id) {
        correlate(id, Messages.MIRAVELO_APPLICATION_WITHDRAWN.getValue());
    }

    @Override
    public void completeAlternativeClarification(ApplicationId id, boolean alternativeFound, BikeId bikeId) {
        String taskId = findTaskId(id, FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID);
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.getValue(), alternativeFound);
        if (bikeId != null) {
            variables.put(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.getValue(), bikeId.value());
        }
        schedule(new EngineCommand.CompleteUserTask(id.value().toString(), taskId, variables));
    }

    @Override
    public void completeReturnClarification(ApplicationId id) {
        String taskId = findTaskId(id, CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID);
        schedule(new EngineCommand.CompleteUserTask(id.value().toString(), taskId, Map.of()));
    }

    private void correlate(ApplicationId id, String messageName) {
        schedule(new EngineCommand.CorrelateMessage(id.value().toString(), messageName));
    }

    private void schedule(EngineCommand command) {
        outbox.schedule(command, command.applicationId());
    }

    private String findTaskId(ApplicationId id, String taskDefinitionKey) {
        List<TaskWithAttachmentAndCommentDto> tasks = translatingErrors(() -> taskApi.queryTasks(null, null, new TaskQueryDto()
                .processInstanceBusinessKey(id.value().toString())
                .taskDefinitionKey(taskDefinitionKey)));
        return tasks.stream()
                .findFirst()
                .map(TaskWithAttachmentAndCommentDto::getId)
                .orElseThrow(() -> new NoSuchElementException(
                        "No active task '" + taskDefinitionKey + "' found for application " + id.value()));
    }
}
