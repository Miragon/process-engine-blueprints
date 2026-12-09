package io.miragon.blueprint.adapter.outbound.cibseven

import dev.bpmcrafters.processengineapi.CommonRestrictions
import dev.bpmcrafters.processengineapi.correlation.CorrelateMessageCmd
import dev.bpmcrafters.processengineapi.correlation.Correlation
import dev.bpmcrafters.processengineapi.correlation.CorrelationApi
import dev.bpmcrafters.processengineapi.process.StartProcessApi
import dev.bpmcrafters.processengineapi.process.StartProcessByMessageCmd
import dev.bpmcrafters.processengineapi.task.CompleteTaskCmd
import dev.bpmcrafters.processengineapi.task.UserTaskCompletionApi
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi
import io.miragon.blueprint.adapter.process.Messages
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.LeasingApplication
import org.cibseven.bpm.engine.MismatchingMessageCorrelationException
import org.springframework.stereotype.Component
import java.util.concurrent.CompletionException

/**
 * Drives the embedded CIB seven engine through the process-engine-api. The application id is used as
 * both the process business key (so the `cancelBikeOrder` call activity keeps the same key) and the
 * correlation key (so later messages correlate to the right instance). The variable names come from
 * the typed process API generated from `bike-leasing.bpmn`.
 *
 * The user tasks are looked up in the [UserTaskSupport] pool (fed by the adapter's
 * user-task delivery) and then completed via the [UserTaskCompletionApi] — the process-engine-api
 * has no server-side task query, so completion always goes through a resolved task id.
 */
@Component
class LeasingProcessAdapter(
    private val startProcessApi: StartProcessApi,
    private val correlationApi: CorrelationApi,
    private val userTaskSupport: UserTaskSupport,
    private val userTaskCompletionApi: UserTaskCompletionApi,
) : LeasingProcess {

    override fun submitRequest(application: LeasingApplication) {
        val start = FlowNodes.StartEventLeasingRequestReceived.Variables
        val key = application.id.value.toString()
        startProcessApi.startProcess(
            cmd = StartProcessByMessageCmd(
                messageName = Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.value,
                payload = mapOf(
                    start.APPLICATION_ID.value to key,
                    start.BIKE_ID.value to application.bikeId.value,
                    start.MONTHLY_NET_INCOME.value to application.monthlyNetIncome,
                    start.AGE.value to application.age,
                    // Preserve the engine business key and seed the global correlation variable.
                    CommonRestrictions.BUSINESS_KEY to key,
                    CommonRestrictions.CORRELATION_KEY to key,
                ),
            ),
        ).join()
    }

    override fun correlateContractSigned(id: ApplicationId) =
        correlate(Messages.MIRAVELO_CONTRACT_SIGNED.value, id)

    override fun correlateHandoverReported(id: ApplicationId) =
        correlate(Messages.MIRAVELO_HANDOVER_REPORTED.value, id)

    override fun correlateApplicationWithdrawn(id: ApplicationId) =
        correlate(Messages.MIRAVELO_APPLICATION_WITHDRAWN.value, id)

    /**
     * Correlates [messageName] to the instance whose global `correlationKey` variable equals the id.
     * Failures are unwrapped from the [CompletionException] the async API wraps them in. A
     * no-longer-valid correlation (the token already left the wait state) is translated into a
     * [NoSuchElementException], which the REST advice maps to a 409, so no engine type leaves the adapter.
     */
    private fun correlate(messageName: String, id: ApplicationId) {
        try {
            correlationApi.correlateMessage(
                cmd = CorrelateMessageCmd(
                    messageName = messageName,
                    payload = emptyMap(),
                    correlation = Correlation.withKey(id.value.toString()),
                    restrictions = CommonRestrictions.builder()
                        .withRestriction("useGlobalCorrelationKey", "true")
                        .build(),
                ),
            ).join()
        } catch (e: CompletionException) {
            throw when (val cause = e.cause) {
                is MismatchingMessageCorrelationException ->
                    NoSuchElementException(
                        "No single instance with correlation key ${id.value} waits for '$messageName': ${cause.message}",
                        cause,
                    )
                null -> e
                else -> cause
            }
        }
    }

    override fun completeAlternativeClarification(
        id: ApplicationId,
        alternativeFound: Boolean,
        bikeId: BikeId?,
    ) {
        val taskId = awaitTaskId(id, FlowNodes.UserTaskClarifyAlternative.id.value)
        val variables = buildMap<String, Any?> {
            put(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.value, alternativeFound)
            bikeId?.let { put(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.value, it.value) }
        }
        userTaskCompletionApi.completeTask(CompleteTaskCmd(taskId, variables)).join()
    }

    override fun completeReturnClarification(id: ApplicationId) {
        val taskId = awaitTaskId(id, CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.id.value)
        userTaskCompletionApi.completeTask(CompleteTaskCmd(taskId, emptyMap())).join()
    }

    /**
     * Resolves the open task id of [taskDefinitionKey] for [id] from the [UserTaskSupport] pool, waiting
     * briefly for the adapter's user-task delivery to hand it over. Fails loudly if none appears.
     */
    private fun awaitTaskId(id: ApplicationId, taskDefinitionKey: String): String {
        val applicationId = id.value.toString()
        val applicationIdKey = FlowNodes.StartEventLeasingRequestReceived.Variables.APPLICATION_ID.value
        repeat(TASK_LOOKUP_ATTEMPTS) {
            userTaskSupport.getAllTasks()
                .filter { it.meta[CommonRestrictions.ACTIVITY_ID] == taskDefinitionKey }
                .firstOrNull { task ->
                    runCatching { userTaskSupport.getPayload(task.taskId)[applicationIdKey] == applicationId }
                        .getOrDefault(false)
                }
                ?.let { return it.taskId }
            Thread.sleep(TASK_LOOKUP_INTERVAL_MS)
        }
        error("No open '$taskDefinitionKey' task for application $applicationId")
    }

    private companion object {
        const val TASK_LOOKUP_ATTEMPTS = 50
        const val TASK_LOOKUP_INTERVAL_MS = 200L
    }
}
