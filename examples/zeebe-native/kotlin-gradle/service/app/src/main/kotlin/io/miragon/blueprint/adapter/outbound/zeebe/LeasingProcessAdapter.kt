package io.miragon.blueprint.adapter.outbound.zeebe

import io.camunda.client.CamundaClient
import io.camunda.client.api.command.ClientHttpException
import io.camunda.client.api.search.enums.UserTaskState
import io.camunda.client.api.search.response.Variable
import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessOutboxPublisher.EngineCommand
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.adapter.process.CancelBikeOrderProcessApi
import io.miragon.blueprint.adapter.process.Messages
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.namastack.outbox.Outbox
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component

/**
 * Drives the Camunda 8 / Zeebe engine through a transactional outbox: every command is stored in the transaction
 * of the use case and sent by [LeasingProcessOutboxPublisher] after the commit. A use case that rolls back tells the engine
 * nothing, and a job worker never reads data the use case has not committed yet. The application id is the outbox
 * key, so the commands of one application reach the engine in order.
 *
 * Completing a user task needs its key, which only the engine knows: the adapter looks the task up in the request,
 * so a missing task still answers the caller (→ 409), and stores the key in the command.
 */
@Component
class LeasingProcessAdapter(
    private val outbox: Outbox,
    private val camundaClient: CamundaClient,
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

    override fun correlateContractSigned(id: ApplicationId) = publish(id, Messages.MIRAVELO_CONTRACT_SIGNED.value)

    override fun correlateHandoverReported(id: ApplicationId) =
        publish(id, Messages.MIRAVELO_HANDOVER_REPORTED.value)

    override fun correlateApplicationWithdrawn(id: ApplicationId) =
        publish(id, Messages.MIRAVELO_APPLICATION_WITHDRAWN.value)

    override fun completeAlternativeClarification(
        id: ApplicationId,
        alternativeFound: Boolean,
        bikeId: BikeId?,
    ) {
        val userTaskKey = findActiveUserTask(FlowNodes.UserTaskClarifyAlternative.id.value, id)
        val variables = buildMap<String, Any> {
            put(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.value, alternativeFound)
            bikeId?.let { put(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.value, it.value) }
        }
        schedule(EngineCommand.CompleteUserTask(id.value.toString(), userTaskKey, variables))
    }

    override fun completeReturnClarification(id: ApplicationId) {
        val userTaskKey = findActiveUserTask(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.id.value, id)
        schedule(EngineCommand.CompleteUserTask(id.value.toString(), userTaskKey, emptyMap()))
    }

    private fun publish(id: ApplicationId, messageName: String) =
        schedule(EngineCommand.PublishMessage(id.value.toString(), messageName))

    private fun schedule(command: EngineCommand) = outbox.schedule(command, command.applicationId)

    private fun findActiveUserTask(elementId: String, id: ApplicationId): Long {
        // Match by reading each open task's applicationId variable rather than filtering the search by
        // process-instance variables: on an Elasticsearch-backed cluster that variable filter is not
        // reliably in sync with the task index (the task is searchable before the filter matches), so
        // it would spuriously find nothing. The per-task variable read is the same path the task inbox
        // uses and stays consistent with the task's own visibility.
        val openTasks = camundaClient.newUserTaskSearchRequest()
            .filter { filter ->
                filter.state(UserTaskState.CREATED)
                filter.elementId(elementId)
            }
            .send()
            .join()
            .items()
        return openTasks
            .firstOrNull { readApplicationId(it.userTaskKey) == id.value.toString() }
            ?.userTaskKey
            ?: throw NoSuchElementException(
                "No active '$elementId' task for application ${id.value}",
            )
    }

    /** Zeebe returns variable values as JSON, so a string comes back quoted — strip the quotes. */
    private fun readApplicationId(userTaskKey: Long): String? =
        searchVariablesOfOpenTask(userTaskKey)
            .firstOrNull { it.name == FlowNodes.StartEventLeasingRequestReceived.Variables.APPLICATION_ID.value }
            ?.value
            ?.removeSurrounding("\"")

    /** A task completed after the search has no variables any more: the engine answers 404, read as none. */
    private fun searchVariablesOfOpenTask(userTaskKey: Long): List<Variable> =
        try {
            camundaClient.newUserTaskVariableSearchRequest(userTaskKey).send().join().items()
        } catch (exception: ClientHttpException) {
            if (exception.code() != HttpStatus.NOT_FOUND.value()) throw exception
            emptyList()
        }
}
