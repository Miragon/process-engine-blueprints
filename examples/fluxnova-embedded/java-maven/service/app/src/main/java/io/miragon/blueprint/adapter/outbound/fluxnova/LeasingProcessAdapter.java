package io.miragon.blueprint.adapter.outbound.fluxnova;

import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi;
import io.miragon.blueprint.adapter.process.Messages;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import org.finos.fluxnova.bpm.engine.MismatchingMessageCorrelationException;
import org.finos.fluxnova.bpm.engine.RuntimeService;
import org.finos.fluxnova.bpm.engine.TaskService;
import org.finos.fluxnova.bpm.engine.task.Task;
import org.springframework.stereotype.Component;

/**
 * Drives the embedded Fluxnova engine. The application id is used as the process business key, so
 * later messages and user-task lookups correlate to the right instance by business key. The variable
 * names come from the typed process API generated from {@code bike-leasing.bpmn}. The fluent engine
 * calls are hidden behind the private helpers at the bottom of this class.
 */
@Component
public class LeasingProcessAdapter implements LeasingProcess {

    private final RuntimeService runtimeService;
    private final TaskService taskService;

    public LeasingProcessAdapter(RuntimeService runtimeService, TaskService taskService) {
        this.runtimeService = runtimeService;
        this.taskService = taskService;
    }

    @Override
    public void submitRequest(LeasingApplication application) {
        Map<String, Object> variables = new HashMap<>();
        variables.put(FlowNodes.StartEventLeasingRequestReceived.Variables.APPLICATION_ID.getValue(),
                application.id().value().toString());
        variables.put(FlowNodes.StartEventLeasingRequestReceived.Variables.BIKE_ID.getValue(), application.bikeId().value());
        variables.put(FlowNodes.StartEventLeasingRequestReceived.Variables.MONTHLY_NET_INCOME.getValue(),
                application.monthlyNetIncome());
        variables.put(FlowNodes.StartEventLeasingRequestReceived.Variables.AGE.getValue(), application.age());
        runtimeService.startProcessInstanceByMessage(
                Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.getValue(),
                application.id().value().toString(),
                variables);
    }

    @Override
    public void correlateContractSigned(ApplicationId id) {
        correlateByBusinessKey(Messages.MIRAVELO_CONTRACT_SIGNED.getValue(), id.value().toString());
    }

    @Override
    public void correlateHandoverReported(ApplicationId id) {
        correlateByBusinessKey(Messages.MIRAVELO_HANDOVER_REPORTED.getValue(), id.value().toString());
    }

    @Override
    public void correlateApplicationWithdrawn(ApplicationId id) {
        correlateByBusinessKey(Messages.MIRAVELO_APPLICATION_WITHDRAWN.getValue(), id.value().toString());
    }

    @Override
    public void completeAlternativeClarification(ApplicationId id, boolean alternativeFound, BikeId bikeId) {
        Map<String, Object> variables = new HashMap<>();
        variables.put(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.getValue(), alternativeFound);
        if (bikeId != null) {
            variables.put(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.getValue(), bikeId.value());
        }
        completeTask(id.value().toString(), FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID, variables);
    }

    @Override
    public void completeReturnClarification(ApplicationId id) {
        completeTask(id.value().toString(), CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID, Map.of());
    }

    /**
     * Correlates {@code messageName} to the single running instance carrying {@code businessKey}. When no
     * instance waits for the message any more, it throws {@link NoSuchElementException} instead of the
     * engine's exception, so no engine type leaves the adapter.
     */
    private void correlateByBusinessKey(String messageName, String businessKey) {
        try {
            runtimeService.createMessageCorrelation(messageName)
                    .processInstanceBusinessKey(businessKey)
                    .correlate();
        } catch (MismatchingMessageCorrelationException exception) {
            throw new NoSuchElementException("No single instance with business key " + businessKey + " waits for '"
                    + messageName + "': " + exception.getMessage(), exception);
        }
    }

    /**
     * Completes the single open {@code taskDefinitionKey} task of the instance carrying
     * {@code businessKey}, passing {@code variables}. Fails loudly when no such task is waiting.
     */
    private void completeTask(String businessKey, String taskDefinitionKey, Map<String, Object> variables) {
        Task task = taskService.createTaskQuery()
                .processInstanceBusinessKey(businessKey)
                .taskDefinitionKey(taskDefinitionKey)
                .singleResult();
        if (task == null) {
            throw new IllegalStateException(
                    "No open '" + taskDefinitionKey + "' task for business key " + businessKey);
        }
        taskService.complete(task.getId(), variables);
    }
}
