package io.miragon.blueprint.adapter.outbound.zeebe;

import io.camunda.client.CamundaClient;
import io.camunda.client.api.command.ClientHttpException;
import io.camunda.client.api.search.enums.UserTaskState;
import io.camunda.client.api.search.response.UserTask;
import io.camunda.client.api.search.response.Variable;
import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessAdapter.EngineCommand;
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
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Drives the Camunda 8 / Zeebe engine through a transactional outbox: every command is stored in the transaction
 * of the use case and sent by {@link LeasingProcessAdapter} after the commit. A use case that rolls back tells the
 * engine nothing, and a job worker never reads data the use case has not committed yet. The application id is the
 * outbox key, so the commands of one application reach the engine in order.
 *
 * <p>Completing a user task needs its key, which only the engine knows: the adapter looks the task up in the
 * request, so a missing task still answers the caller (→ 409), and stores the key in the command.
 */
@Component
public class LeasingProcessOutboxAdapter implements LeasingProcess {

    private final Outbox outbox;

    private final CamundaClient camundaClient;

    public LeasingProcessOutboxAdapter(Outbox outbox, CamundaClient camundaClient) {
        this.outbox = outbox;
        this.camundaClient = camundaClient;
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
        publish(id, Messages.MIRAVELO_CONTRACT_SIGNED.getValue());
    }

    @Override
    public void correlateHandoverReported(ApplicationId id) {
        publish(id, Messages.MIRAVELO_HANDOVER_REPORTED.getValue());
    }

    @Override
    public void correlateApplicationWithdrawn(ApplicationId id) {
        publish(id, Messages.MIRAVELO_APPLICATION_WITHDRAWN.getValue());
    }

    @Override
    public void completeAlternativeClarification(ApplicationId id, boolean alternativeFound, BikeId bikeId) {
        long userTaskKey = findActiveUserTask(FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID, id);
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.getValue(), alternativeFound);
        if (bikeId != null) {
            variables.put(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.getValue(), bikeId.value());
        }
        schedule(new EngineCommand.CompleteUserTask(id.value().toString(), userTaskKey, variables));
    }

    @Override
    public void completeReturnClarification(ApplicationId id) {
        long userTaskKey = findActiveUserTask(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID, id);
        schedule(new EngineCommand.CompleteUserTask(id.value().toString(), userTaskKey, Map.of()));
    }

    private void publish(ApplicationId id, String messageName) {
        schedule(new EngineCommand.PublishMessage(id.value().toString(), messageName));
    }

    private void schedule(EngineCommand command) {
        outbox.schedule(command, command.applicationId());
    }

    private long findActiveUserTask(String elementId, ApplicationId id) {
        // Match by reading each open task's applicationId variable rather than filtering the search by
        // process-instance variables: on an Elasticsearch-backed cluster that variable filter is not
        // reliably in sync with the task index (the task is searchable before the filter matches), so
        // it would spuriously find nothing. The per-task variable read is the same path the task inbox
        // uses and stays consistent with the task's own visibility.
        List<UserTask> openTasks = camundaClient.newUserTaskSearchRequest()
            .filter(filter -> {
                filter.state(UserTaskState.CREATED);
                filter.elementId(elementId);
            })
            .send()
            .join()
            .items();
        String applicationId = id.value().toString();
        return openTasks.stream()
            .filter(task -> readApplicationId(task.getUserTaskKey()).filter(applicationId::equals).isPresent())
            .findFirst()
            .map(UserTask::getUserTaskKey)
            .orElseThrow(() -> new NoSuchElementException(
                "No active '" + elementId + "' task for application " + id.value()));
    }

    /** Zeebe returns variable values as JSON, so a string comes back quoted — strip the quotes. */
    private Optional<String> readApplicationId(long userTaskKey) {
        String applicationIdVariable = FlowNodes.StartEventLeasingRequestReceived.Variables.APPLICATION_ID.getValue();
        return searchVariablesOfOpenTask(userTaskKey).stream()
            .filter(variable -> applicationIdVariable.equals(variable.getName()))
            .findFirst()
            .map(Variable::getValue)
            .map(LeasingProcessOutboxAdapter::removeSurroundingQuotes);
    }

    /** A task completed after the search has no variables any more: the engine answers 404, read as none. */
    private List<Variable> searchVariablesOfOpenTask(long userTaskKey) {
        try {
            return camundaClient.newUserTaskVariableSearchRequest(userTaskKey).send().join().items();
        } catch (ClientHttpException exception) {
            if (exception.code() != HttpStatus.NOT_FOUND.value()) {
                throw exception;
            }
            return List.of();
        }
    }

    private static String removeSurroundingQuotes(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }
}
