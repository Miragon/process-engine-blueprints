package io.miragon.blueprint.adapter.outbound.engine

import io.miragon.blueprint.adapter.outbound.engine.EngineErrorMapper.translatingErrors
import io.miragon.blueprint.adapter.outbound.engine.LeasingProcessOutboxPublisher.EngineCommand
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi
import io.miragon.blueprint.adapter.process.Messages
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.namastack.outbox.Outbox
import org.cibseven.rest.client.api.TaskApi
import org.springframework.stereotype.Component

/**
 * Drives the remote engine through a transactional outbox: every command is stored in the transaction of the use
 * case and sent by [LeasingProcessOutboxPublisher] after the commit. A use case that rolls back tells the engine
 * nothing, and an external-task worker never reads data the use case has not committed yet. The application id is
 * the outbox key, so the commands of one application reach the engine in order.
 *
 * Completing a user task needs its id, which only the engine knows: the adapter looks the task up in the request,
 * so a missing task still answers the caller (→ 409), and stores the id in the command.
 */
@Component
class RemoteLeasingProcessAdapter(
    private val outbox: Outbox,
    private val taskApi: TaskApi,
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

    override fun correlateContractSigned(id: ApplicationId) = correlate(id, Messages.MIRAVELO_CONTRACT_SIGNED.value)

    override fun correlateHandoverReported(id: ApplicationId) =
        correlate(id, Messages.MIRAVELO_HANDOVER_REPORTED.value)

    override fun correlateApplicationWithdrawn(id: ApplicationId) =
        correlate(id, Messages.MIRAVELO_APPLICATION_WITHDRAWN.value)

    override fun completeAlternativeClarification(
        id: ApplicationId,
        alternativeFound: Boolean,
        bikeId: BikeId?,
    ) {
        val taskId = findTaskId(id, FlowNodes.UserTaskClarifyAlternative.id.value)
        val variables = buildMap<String, Any> {
            put(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.value, alternativeFound)
            bikeId?.let { put(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.value, it.value) }
        }
        schedule(EngineCommand.CompleteUserTask(id.value.toString(), taskId, variables))
    }

    override fun completeReturnClarification(id: ApplicationId) {
        val taskId = findTaskId(id, CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.id.value)
        schedule(EngineCommand.CompleteUserTask(id.value.toString(), taskId, emptyMap()))
    }

    private fun correlate(id: ApplicationId, messageName: String) =
        schedule(EngineCommand.CorrelateMessage(id.value.toString(), messageName))

    private fun schedule(command: EngineCommand) = outbox.schedule(command, command.applicationId)

    private fun findTaskId(id: ApplicationId, taskDefinitionKey: String): String {
        val tasks = translatingErrors {
            taskApi.getTasks(
                processInstanceBusinessKey = id.value.toString(),
                taskDefinitionKey = taskDefinitionKey,
            )
        }
        return tasks.firstOrNull()?.id
            ?: throw NoSuchElementException("No active task '$taskDefinitionKey' found for application ${id.value}")
    }
}
