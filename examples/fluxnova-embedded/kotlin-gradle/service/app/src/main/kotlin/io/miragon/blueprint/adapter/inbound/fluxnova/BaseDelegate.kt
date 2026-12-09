package io.miragon.blueprint.adapter.inbound.fluxnova

import mu.KotlinLogging
import org.finos.fluxnova.bpm.engine.delegate.BpmnError
import org.finos.fluxnova.bpm.engine.delegate.DelegateExecution
import org.finos.fluxnova.bpm.engine.delegate.JavaDelegate

/**
 * Base for all JavaDelegates: wraps the work in a try/catch so failures are logged consistently and
 * re-thrown for the engine to handle. A [BpmnError] is a path the model expects, not a failure: it is
 * logged at info, without a stack trace.
 */
abstract class BaseDelegate : JavaDelegate {

    protected val log = KotlinLogging.logger {}

    override fun execute(execution: DelegateExecution) {
        try {
            executeTask(execution)
        } catch (e: BpmnError) {
            log.info { "Task '${execution.currentActivityId}' ends with BPMN error '${e.errorCode}': ${e.message}" }
            throw e
        } catch (e: Exception) {
            log.error(e) { "Error while processing Fluxnova task '${execution.currentActivityId}'" }
            throw e
        }
    }

    abstract fun executeTask(execution: DelegateExecution)
}
