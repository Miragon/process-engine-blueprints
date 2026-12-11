package io.miragon.blueprint.adapter.outbound.zeebe

import io.camunda.client.CamundaClient
import io.camunda.client.api.command.ClientException
import io.camunda.client.api.command.ClientHttpException
import io.camunda.client.api.command.ClientStatusException
import io.grpc.Status
import io.namastack.outbox.annotation.OutboxFallbackHandler
import io.namastack.outbox.annotation.OutboxHandler
import io.namastack.outbox.handler.OutboxFailureContext
import io.namastack.outbox.handler.OutboxFallbackDisposition
import mu.KotlinLogging
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import java.time.Duration

/**
 * Sends the engine commands that [LeasingProcessAdapter] scheduled, once their transaction has committed.
 * namastack-outbox calls [send] for every record, in the order of their application, and repeats a command that
 * fails until its retries are spent.
 *
 * A repeated command must not act twice. A message carries the id `<applicationId>-<messageName>`, and Zeebe
 * refuses a second message with that id while the first one is buffered: ALREADY_EXISTS means it was delivered.
 * A user task that is gone (NOT_FOUND) was completed by an earlier attempt. Every other error is thrown, so the
 * outbox tries again.
 *
 * Zeebe has no business key: the application id is the correlation key of every message.
 */
@Component
class LeasingProcessOutboxPublisher(
    private val camundaClient: CamundaClient,
) {

    private val log = KotlinLogging.logger {}

    /**
     * A command for the engine, stored as JSON in the outbox. namastack keeps the class name in `record_type` to
     * read the record back, so renaming or moving these classes strands the records still waiting: let the outbox
     * drain before such a change.
     */
    sealed interface EngineCommand {
        val applicationId: String

        data class StartProcessByMessage(
            override val applicationId: String,
            val messageName: String,
            val variables: Map<String, Any>,
        ) : EngineCommand

        data class PublishMessage(
            override val applicationId: String,
            val messageName: String,
        ) : EngineCommand

        data class CompleteUserTask(
            override val applicationId: String,
            val userTaskKey: Long,
            val variables: Map<String, Any>,
        ) : EngineCommand
    }

    @OutboxHandler(id = "zeebe-engine-command")
    fun send(command: EngineCommand) {
        when (command) {
            is EngineCommand.StartProcessByMessage ->
                publish(command.applicationId, command.messageName, command.variables)
            is EngineCommand.PublishMessage -> publish(command.applicationId, command.messageName, emptyMap())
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

    private fun publish(applicationId: String, messageName: String, variables: Map<String, Any>) {
        try {
            camundaClient.newPublishMessageCommand()
                .messageName(messageName)
                .correlationKey(applicationId)
                .messageId("$applicationId-$messageName")
                .variables(variables)
                .timeToLive(MESSAGE_TIME_TO_LIVE)
                .send()
                .join()
        } catch (exception: ClientException) {
            if (!exception.isRejectedAs(Status.Code.ALREADY_EXISTS, HttpStatus.CONFLICT)) throw exception
            log.info { "Message $messageName of application $applicationId was published before" }
        }
    }

    private fun complete(command: EngineCommand.CompleteUserTask) {
        try {
            camundaClient.newCompleteUserTaskCommand(command.userTaskKey).variables(command.variables).send().join()
        } catch (exception: ClientException) {
            if (!exception.isRejectedAs(Status.Code.NOT_FOUND, HttpStatus.NOT_FOUND)) throw exception
            log.info { "User task ${command.userTaskKey} of application ${command.applicationId} was completed before" }
        }
    }

    private fun ClientException.isRejectedAs(grpcCode: Status.Code, httpStatus: HttpStatus): Boolean =
        when (this) {
            is ClientStatusException -> statusCode == grpcCode
            is ClientHttpException -> code() == httpStatus.value()
            else -> false
        }

    private companion object {
        /**
         * How long Zeebe buffers a message no subscription is waiting for yet. It counts from the publication, so
         * the outbox sending later does not shorten it; it is also how long Zeebe recognises a repeated message id.
         */
        val MESSAGE_TIME_TO_LIVE: Duration = Duration.ofSeconds(10)
    }
}
