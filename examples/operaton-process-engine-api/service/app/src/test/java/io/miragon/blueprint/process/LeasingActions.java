package io.miragon.blueprint.process;

import static org.awaitility.Awaitility.await;

import com.tngtech.jgiven.annotation.Description;
import com.tngtech.jgiven.annotation.Quoted;
import dev.bpmcrafters.processengineapi.CommonRestrictions;
import dev.bpmcrafters.processengineapi.correlation.Correlation;
import dev.bpmcrafters.processengineapi.testing.config.ProcessTestPollingConfiguration;
import dev.bpmcrafters.processengineapi.testing.jgiven.ActionStage;
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi;
import io.miragon.blueprint.adapter.process.Messages;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.bpmn.runtime.FlowNode;
import io.miragon.bpmn.runtime.MessageName;
import java.util.HashMap;
import java.util.Map;

/**
 * The business events of a leasing case, on the engine-agnostic steps of process-engine-api-testing.
 * The scenario only sends events and waits: the application's workers handle the service tasks and its
 * job executor runs the asynchronous continuations.
 */
public class LeasingActions extends ActionStage<LeasingActions> {

    public static final BikeId REQUESTED_BIKE = new BikeId("BIKE-TEST");

    private static final String USE_GLOBAL_CORRELATION_KEY = "useGlobalCorrelationKey";

    @Description("the application $id of a customer aged $age with a monthly net income of $income is received")
    public LeasingActions applicationIsReceived(@Quoted ApplicationId id, int age, double income) {
        String key = id.value().toString();
        Map<String, Object> payload = new HashMap<>();
        payload.put(FlowNodes.StartEventLeasingRequestReceived.Variables.APPLICATION_ID.getValue(), key);
        payload.put(FlowNodes.StartEventLeasingRequestReceived.Variables.BIKE_ID.getValue(), REQUESTED_BIKE.value());
        payload.put(FlowNodes.StartEventLeasingRequestReceived.Variables.MONTHLY_NET_INCOME.getValue(), income);
        payload.put(FlowNodes.StartEventLeasingRequestReceived.Variables.AGE.getValue(), age);
        payload.put(CommonRestrictions.BUSINESS_KEY, key);
        payload.put(CommonRestrictions.CORRELATION_KEY, key);
        return processIsStartedByMessage(Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.getValue(), payload);
    }

    @Description("the process waits at $node")
    public LeasingActions processWaitsAt(@Quoted FlowNode node) {
        return processWaitsInElement(node.getId().getValue());
    }

    /**
     * Waits until the process has passed {@code node}. For a node no wait state follows, e.g. the end of a
     * non-interrupting branch: the library only waits for wait states.
     */
    @Description("the process passes $node")
    public LeasingActions processPasses(@Quoted FlowNode node) {
        ProcessTestPollingConfiguration polling = processTestContext.diagnostics().getPollingConfiguration();
        await()
            .pollInterval(polling.getPollInterval())
            .atMost(polling.getTimeout())
            .ignoreException(IllegalArgumentException.class)
            .until(() -> {
                assertApi().processHasPassed(requireInstanceId(), Map.of(), node.getId().getValue());
                return true;
            });
        return self();
    }

    @Description("message $message arrives for application $id")
    public LeasingActions messageArrives(@Quoted MessageName message, @Quoted ApplicationId id) {
        return messageIsCorrelated(
            message.getValue(),
            Correlation.withKey(id.value().toString()),
            Map.of(),
            // Operaton: correlate on the process-wide `correlationKey` variable, as LeasingProcessAdapter does
            CommonRestrictions.builder().withRestriction(USE_GLOBAL_CORRELATION_KEY, "true").build());
    }

    @Description("the customer accepts the alternative bike $bikeId")
    public LeasingActions alternativeIsAccepted(@Quoted BikeId bikeId) {
        return alternativeIsClarified(Map.of(
            FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.getValue(), true,
            FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.getValue(), bikeId.value()));
    }

    @Description("the customer declines an alternative bike")
    public LeasingActions alternativeIsDeclined() {
        return alternativeIsClarified(Map.of(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.getValue(), false));
    }

    @Description("the return of the ordered bike is clarified with the dealer")
    public LeasingActions returnIsClarified() {
        return userTaskIsCompleted(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID, Map.of());
    }

    private LeasingActions alternativeIsClarified(Map<String, Object> payload) {
        return userTaskIsCompleted(
            FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID,
            payload,
            CommonRestrictions.builder().withRestriction(CommonRestrictions.PROCESS_INSTANCE_ID, requireInstanceId()).build());
    }
}
