package io.miragon.blueprint.adapter.inbound.fluxnova;

import org.finos.fluxnova.bpm.engine.delegate.BpmnError;
import org.finos.fluxnova.bpm.engine.delegate.DelegateExecution;
import org.finos.fluxnova.bpm.engine.delegate.JavaDelegate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Base for all JavaDelegates: wraps the work in a try/catch so failures are logged consistently and
 * re-thrown for the engine to handle. A {@link BpmnError} is a path the model expects, not a failure: it is
 * logged at info, without a stack trace.
 */
public abstract class BaseDelegate implements JavaDelegate {

    protected final Logger log = LoggerFactory.getLogger(getClass());

    @Override
    public void execute(DelegateExecution execution) throws Exception {
        try {
            executeTask(execution);
        } catch (BpmnError e) {
            log.info("Task '{}' ends with BPMN error '{}': {}", execution.getCurrentActivityId(), e.getErrorCode(),
                    e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("Error while processing Fluxnova task '{}'", execution.getCurrentActivityId(), e);
            throw e;
        }
    }

    protected abstract void executeTask(DelegateExecution execution) throws Exception;
}
