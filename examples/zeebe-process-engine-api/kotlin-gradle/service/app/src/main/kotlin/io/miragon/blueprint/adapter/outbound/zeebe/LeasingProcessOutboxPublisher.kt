package io.miragon.blueprint.adapter.outbound.zeebe

import dev.bpmcrafters.processengineapi.correlation.CorrelateMessageCmd
import dev.bpmcrafters.processengineapi.correlation.Correlation
import dev.bpmcrafters.processengineapi.correlation.CorrelationApi
import dev.bpmcrafters.processengineapi.process.StartProcessApi
import dev.bpmcrafters.processengineapi.process.StartProcessByMessageCmd
import dev.bpmcrafters.processengineapi.task.CompleteTaskCmd
import dev.bpmcrafters.processengineapi.task.UserTaskCompletionApi
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport
import io.namastack.outbox.annotation.OutboxFallbackHandler
import io.namastack.outbox.annotation.OutboxHandler
import io.namastack.outbox.handler.OutboxFailureContext
import io.namastack.outbox.handler.OutboxFallbackDisposition
import mu.KotlinLogging
import org.springframework.stereotype.Component

/**
 * Sends the engine commands that [LeasingProcessAdapter] scheduled to Camunda 8 / Zeebe through the
 * process-engine-api, once their transaction has committed. namastack-outbox calls [send] for every record, in the
 * order of their application, and repeats a command that fails until its retries are spent.
 *
 * Zeebe has no business key, so the application id travels as a process variable and is the correlation key of every
 * message. The process-engine-api carries no message id, so Zeebe cannot recognise a repeated message: a start or a
 * message whose first attempt did reach the engine is published again on a retry. A user task whose completion fails
 * and that has left the [UserTaskSupport] pool was completed before, by an earlier attempt or by the process moving on.
 */
@Component
class LeasingProcessOutboxPublisher(
    private val startProcessApi: StartProcessApi,
    private val correlationApi: CorrelationApi,
    private val userTaskSupport: UserTaskSupport,
    private val userTaskCompletionApi: UserTaskCompletionApi,
) {

    private val log = KotlinLogging.logger {}

    /**
     * A command for the engine, stored as JSON in the outbox. namastack keeps the class name in `record_type` to read
     * the record back, so renaming or moving these classes strands the records still waiting: let the outbox drain
     * before such a change.
     */
    sealed interface EngineCommand {
        val applicationId: String

        data class StartProcessByMessage(
            override val applicationId: String,
            val messageName: String,
            val variables: Map<String, Any>,
        ) : EngineCommand

        data class CorrelateMessage(
            override val applicationId: String,
            val messageName: String,
        ) : EngineCommand

        data class CompleteUserTask(
            override val applicationId: String,
            val taskId: String,
            val variables: Map<String, Any>,
        ) : EngineCommand
    }

    @OutboxHandler(id = "process-engine-api-command")
    fun send(command: EngineCommand) {
        when (command) {
            is EngineCommand.StartProcessByMessage -> start(command)
            is EngineCommand.CorrelateMessage -> correlate(command)
            is EngineCommand.CompleteUserTask -> complete(command)
        }
    }

    /** Leaves the record FAILED, so the later commands of the application wait until an operator steps in. */
    @OutboxFallbackHandler(disposition = OutboxFallbackDisposition.FAIL)
    fun giveUp(command: EngineCommand, failure: OutboxFailureContext) {
        log.error(failure.lastFailure) {
            "Gave up sending $command after ${failure.failureCount} attempts; " +
                "the later commands of application ${command.applicationId} wait for it"
        }
    }

    private fun start(command: EngineCommand.StartProcessByMessage) {
        startProcessApi.startProcess(StartProcessByMessageCmd(command.messageName, command.variables)).join()
        log.info { "Started the leasing process for application ${command.applicationId}" }
    }

    private fun correlate(command: EngineCommand.CorrelateMessage) {
        correlationApi.correlateMessage(
            CorrelateMessageCmd(command.messageName, emptyMap(), Correlation.withKey(command.applicationId)),
        ).join()
        log.info { "Published '${command.messageName}' for application ${command.applicationId}" }
    }

    private fun complete(command: EngineCommand.CompleteUserTask) {
        try {
            userTaskCompletionApi.completeTask(CompleteTaskCmd(command.taskId, command.variables)).join()
            log.info { "Completed task ${command.taskId} of application ${command.applicationId}" }
        } catch (exception: RuntimeException) {
            if (userTaskSupport.getAllTasks().any { it.taskId == command.taskId }) throw exception
            log.info { "Task ${command.taskId} of application ${command.applicationId} was completed before" }
        }
    }
}
