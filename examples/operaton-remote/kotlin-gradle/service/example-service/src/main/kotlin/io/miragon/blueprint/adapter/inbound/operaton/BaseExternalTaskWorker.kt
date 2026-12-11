package io.miragon.blueprint.adapter.inbound.operaton

import mu.KotlinLogging
import org.operaton.bpm.client.task.ExternalTask
import org.operaton.bpm.client.task.ExternalTaskHandler
import org.operaton.bpm.client.task.ExternalTaskService

/**
 * Base for all remote external-task workers — the remote counterpart to the embedded blueprint's
 * `BaseDelegate`. A worker does its work in [executeTask] and answers with an [Outcome]; the base reports it to
 * the remote engine. An exception from [executeTask] becomes [Outcome.Failed], which reports the task as a
 * **failure** (`handleFailure`). Retries are the remote engine's equivalent of a delegate's
 * `failedJobRetryTimeCycle`: instead of a BPMN attribute, the worker decides how many times a failed task is
 * re-attempted and how long the engine waits between attempts. The defaults mean "fail once, raise the incident
 * immediately"; a worker overrides [failureRetries] / [failureRetryTimeoutMs] to get a visible retry countdown
 * before the incident (see [OrderBikeWorker]).
 *
 * Only a failure of the work spends a retry. When the engine does not take the outcome (reporting it throws), the
 * work is already done: the base logs it and does nothing else. The lock expires, the engine delivers the task
 * again, and the guards of the use case answer the repeated delivery.
 */
abstract class BaseExternalTaskWorker : ExternalTaskHandler {

    protected val log = KotlinLogging.logger {}

    /** Retries granted on the first failure before the engine raises an incident. 0 = fail immediately. */
    protected open val failureRetries: Int = 0

    /** How long the engine waits before making a failed task available again, in milliseconds. */
    protected open val failureRetryTimeoutMs: Long = 0L

    override fun execute(externalTask: ExternalTask, externalTaskService: ExternalTaskService) =
        reportToEngine(outcomeOf(externalTask), externalTask, externalTaskService)

    abstract fun executeTask(externalTask: ExternalTask): Outcome

    private fun outcomeOf(externalTask: ExternalTask): Outcome =
        try {
            executeTask(externalTask)
        } catch (e: Exception) {
            log.error(e) { "Error while processing external task '${externalTask.topicName}'" }
            Outcome.Failed(e, failureRetries, failureRetryTimeoutMs)
        }

    private fun reportToEngine(outcome: Outcome, externalTask: ExternalTask, externalTaskService: ExternalTaskService) {
        try {
            outcome.reportTo(externalTask, externalTaskService)
        } catch (e: Exception) {
            log.warn(e) {
                "Could not report external task '${externalTask.topicName}' to the engine; " +
                    "it is delivered again once its lock expires"
            }
        }
    }

    /** What the engine is told once the work is done or has failed. */
    sealed interface Outcome {

        fun reportTo(externalTask: ExternalTask, externalTaskService: ExternalTaskService)

        /** Completes the task, with the output variables the process continues with. */
        data class Completed(val variables: Map<String, Any> = emptyMap()) : Outcome {
            override fun reportTo(externalTask: ExternalTask, externalTaskService: ExternalTaskService) =
                externalTaskService.complete(externalTask, variables)
        }

        /** Raises a BPMN error, caught by a boundary event of the task. */
        data class BpmnError(val errorCode: String, val errorMessage: String?) : Outcome {
            override fun reportTo(externalTask: ExternalTask, externalTaskService: ExternalTaskService) =
                externalTaskService.handleBpmnError(externalTask, errorCode, errorMessage)
        }

        /**
         * Reports a failure of the work and spends a retry. On the first failure the engine reports
         * `retries == null`, so the worker's full budget is granted; each later failure decrements it, and at 0 the
         * engine raises the incident.
         */
        data class Failed(val cause: Exception, val failureRetries: Int, val failureRetryTimeoutMs: Long) : Outcome {
            override fun reportTo(externalTask: ExternalTask, externalTaskService: ExternalTaskService) {
                val remainingRetries = externalTask.retries?.let { it - 1 } ?: failureRetries
                externalTaskService.handleFailure(
                    externalTask,
                    cause.message ?: "Error while processing external task",
                    cause.stackTraceToString(),
                    remainingRetries.coerceAtLeast(0),
                    failureRetryTimeoutMs,
                )
            }
        }
    }
}
