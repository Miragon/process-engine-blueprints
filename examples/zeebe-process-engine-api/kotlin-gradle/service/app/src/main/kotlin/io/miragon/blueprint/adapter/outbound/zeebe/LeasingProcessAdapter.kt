package io.miragon.blueprint.adapter.outbound.zeebe

import dev.bpmcrafters.processengineapi.CommonRestrictions
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport
import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessOutboxPublisher.EngineCommand
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi
import io.miragon.blueprint.adapter.process.Messages
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.namastack.outbox.Outbox
import org.springframework.stereotype.Component

/**
 * Drives the Camunda 8 / Zeebe engine through a transactional outbox: every command is stored in the transaction
 * of the use case and sent by [LeasingProcessOutboxPublisher] after the commit. A use case that rolls back tells the engine
 * nothing, and a worker never reads data the use case has not committed yet. The application id is the outbox key,
 * so the commands of one application reach the engine in order.
 *
 * Completing a user task needs its id, which only the engine knows: the adapter looks the task up in the
 * [UserTaskSupport] pool (fed by the adapter's user-task delivery) in the request, so a missing task still answers
 * the caller (→ 409), and stores the id in the command. The process-engine-api has no server-side task query.
 */
@Component
class LeasingProcessAdapter(
    private val outbox: Outbox,
    private val userTaskSupport: UserTaskSupport,
) : LeasingProcess {

    override fun submitRequest(application: LeasingApplication) {
        val start = FlowNodes.StartEventLeasingRequestReceived.Variables
        val applicationId = application.id.value.toString()
        schedule(
            EngineCommand.StartProcessByMessage(
                applicationId = applicationId,
                messageName = Messages.MIRAVELO_LEASING_REQUEST_RECEIVED.value,
                variables = mapOf(
                    start.APPLICATION_ID.value to applicationId,
                    start.BIKE_ID.value to application.bikeId.value,
                    start.MONTHLY_NET_INCOME.value to application.monthlyNetIncome,
                    start.AGE.value to application.age,
                ),
            ),
        )
    }

    override fun correlateContractSigned(id: ApplicationId) =
        correlate(Messages.MIRAVELO_CONTRACT_SIGNED.value, id)

    override fun correlateHandoverReported(id: ApplicationId) =
        correlate(Messages.MIRAVELO_HANDOVER_REPORTED.value, id)

    override fun correlateApplicationWithdrawn(id: ApplicationId) =
        correlate(Messages.MIRAVELO_APPLICATION_WITHDRAWN.value, id)

    override fun completeAlternativeClarification(
        id: ApplicationId,
        alternativeFound: Boolean,
        bikeId: BikeId?,
    ) {
        val taskId = awaitTaskId(id, FlowNodes.UserTaskClarifyAlternative.id.value)
        val variables = buildMap<String, Any> {
            put(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.value, alternativeFound)
            bikeId?.let { put(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.value, it.value) }
        }
        schedule(EngineCommand.CompleteUserTask(id.value.toString(), taskId, variables))
    }

    override fun completeReturnClarification(id: ApplicationId) {
        val taskId = awaitTaskId(id, CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.id.value)
        schedule(EngineCommand.CompleteUserTask(id.value.toString(), taskId, emptyMap()))
    }

    private fun correlate(messageName: String, id: ApplicationId) =
        schedule(EngineCommand.CorrelateMessage(id.value.toString(), messageName))

    private fun schedule(command: EngineCommand) = outbox.schedule(command, command.applicationId)

    /**
     * Resolves the open [taskDefinitionKey] task id for [id] from the [UserTaskSupport] pool, waiting
     * briefly for the adapter's user-task delivery to hand it over. Fails with
     * [NoSuchElementException], which the REST advice maps to a 409: the token is not at this task.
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
            try {
                Thread.sleep(TASK_LOOKUP_INTERVAL_MS)
            } catch (e: InterruptedException) {
                // Keep the interrupt visible and fail with an unchecked exception, which also rolls back the
                // surrounding @Transactional use case; Spring's default rule would commit a checked one.
                Thread.currentThread().interrupt()
                throw IllegalStateException("Interrupted while waiting for the '$taskDefinitionKey' task", e)
            }
        }
        throw NoSuchElementException(
            "No active '$taskDefinitionKey' task for application $applicationId",
        )
    }

    private companion object {
        const val TASK_LOOKUP_ATTEMPTS = 50
        const val TASK_LOOKUP_INTERVAL_MS = 200L
    }
}
