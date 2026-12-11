package io.miragon.blueprint.adapter.process

import com.tngtech.jgiven.annotation.Description
import com.tngtech.jgiven.annotation.Quoted
import dev.bpmcrafters.processengineapi.CommonRestrictions
import dev.bpmcrafters.processengineapi.correlation.Correlation
import dev.bpmcrafters.processengineapi.testing.jgiven.ActionStage
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.bpmn.runtime.FlowNode
import io.miragon.bpmn.runtime.MessageName
import org.awaitility.Awaitility.await

/**
 * The business events of a leasing case, on the engine-agnostic steps of process-engine-api-testing.
 * The scenario only sends events and waits: the application's workers handle the service tasks and its
 * job executor runs the asynchronous continuations.
 */
open class LeasingActions : ActionStage<LeasingActions>() {

    @Description("the application \$id of a customer aged \$age with a monthly net income of \$income is received")
    open fun applicationIsReceived(
        @Quoted id: ApplicationId,
        age: Int,
        income: Double,
    ): LeasingActions {
        val start = FlowNodes.StartEventLeasingRequestReceived.Variables
        val key = id.value.toString()
        return processIsStartedByMessage(
            Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.value,
            mapOf(
                start.APPLICATION_ID.value to key,
                start.BIKE_ID.value to REQUESTED_BIKE.value,
                start.MONTHLY_NET_INCOME.value to income,
                start.AGE.value to age,
            ),
        )
    }

    @Description("the process waits at \$node")
    open fun processWaitsAt(@Quoted node: FlowNode): LeasingActions = processWaitsInElement(node.id.value)

    /**
     * Waits until the process has passed [node]. For a node no wait state follows, e.g. the end of a
     * non-interrupting branch: the library only waits for wait states.
     */
    @Description("the process passes \$node")
    open fun processPasses(@Quoted node: FlowNode): LeasingActions = step {
        val polling = processTestContext.diagnostics().pollingConfiguration
        await()
            .pollInterval(polling.pollInterval)
            .atMost(polling.timeout)
            .ignoreException(IllegalArgumentException::class.java)
            .until { assertApi().processHasPassed(requireInstanceId(), emptyMap(), node.id.value).let { true } }
    }

    @Description("message \$message arrives for application \$id")
    open fun messageArrives(@Quoted message: MessageName, @Quoted id: ApplicationId): LeasingActions =
        // Zeebe: the catch events subscribe with the application id as their correlation key
        messageIsCorrelated(message.value, Correlation.withKey(id.value.toString()))

    @Description("the customer accepts the alternative bike \$bikeId")
    open fun alternativeIsAccepted(@Quoted bikeId: BikeId): LeasingActions =
        alternativeIsClarified(
            mapOf(
                FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.value to true,
                FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.value to bikeId.value,
            ),
        )

    @Description("the customer declines an alternative bike")
    open fun alternativeIsDeclined(): LeasingActions =
        alternativeIsClarified(mapOf(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.value to false))

    @Description("the return of the ordered bike is clarified with the dealer")
    open fun returnIsClarified(): LeasingActions =
        userTaskIsCompleted(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.id.value)

    private fun alternativeIsClarified(payload: Map<String, Any?>): LeasingActions =
        userTaskIsCompleted(
            FlowNodes.UserTaskClarifyAlternative.id.value,
            payload,
            CommonRestrictions.builder().withRestriction(CommonRestrictions.PROCESS_INSTANCE_ID, requireInstanceId()).build(),
        )

    companion object {
        val REQUESTED_BIKE = BikeId("BIKE-TEST")
    }
}
