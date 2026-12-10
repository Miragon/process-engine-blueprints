package io.miragon.blueprint.adapter.inbound.cibseven;

import org.cibseven.bpm.client.task.ExternalTask;
import org.cibseven.bpm.client.task.ExternalTaskHandler;
import org.cibseven.bpm.client.task.ExternalTaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;

/**
 * Base for all remote external-task workers — the remote counterpart to the embedded blueprint's
 * {@code BaseDelegate}. A worker does its work in {@link #executeTask} and answers with an {@link Outcome}; the
 * base reports it to the remote engine. On an exception from {@link #executeTask} it reports the task as a
 * <b>failure</b> ({@code handleFailure}). Retries are the remote engine's equivalent of a delegate's
 * {@code failedJobRetryTimeCycle}: instead of a BPMN attribute, the worker decides how many times a failed task is
 * re-attempted and how long the engine waits between attempts. The defaults mean "fail once, raise the incident
 * immediately"; a worker overrides {@link #failureRetries()} / {@link #failureRetryTimeoutMs()} to get a visible
 * retry countdown before the incident (see {@link OrderBikeWorker}).
 *
 * <p>Only a failure of the work spends a retry. When the engine does not take the outcome ({@code complete} or
 * {@code handleBpmnError} throws), the work is already done: the base logs it and does nothing else. The lock
 * expires, the engine delivers the task again, and the guards of the use case answer the repeated delivery.
 */
public abstract class BaseExternalTaskWorker implements ExternalTaskHandler {

    protected static final Logger log = LoggerFactory.getLogger(BaseExternalTaskWorker.class);

    /** Retries granted on the first failure before the engine raises an incident. 0 = fail immediately. */
    protected int failureRetries() {
        return 0;
    }

    /** How long the engine waits before making a failed task available again, in milliseconds. */
    protected long failureRetryTimeoutMs() {
        return 0L;
    }

    @Override
    public void execute(ExternalTask externalTask, ExternalTaskService externalTaskService) {
        Outcome outcome;
        try {
            outcome = executeTask(externalTask);
        } catch (Exception e) {
            reportFailure(externalTask, externalTaskService, e);
            return;
        }
        try {
            outcome.reportTo(externalTask, externalTaskService);
        } catch (Exception e) {
            log.warn("Could not report external task '{}' to the engine; it is delivered again once its lock expires",
                    externalTask.getTopicName(), e);
        }
    }

    public abstract Outcome executeTask(ExternalTask externalTask);

    private void reportFailure(ExternalTask externalTask, ExternalTaskService externalTaskService, Exception e) {
        log.error("Error while processing external task '{}'", externalTask.getTopicName(), e);
        // On the first failure the engine reports `retries == null`, so grant the full budget; on
        // each subsequent failure decrement it. At 0 the engine raises the incident.
        Integer retries = externalTask.getRetries();
        int remainingRetries = retries != null ? retries - 1 : failureRetries();
        String message = e.getMessage();
        externalTaskService.handleFailure(
                externalTask,
                message != null ? message : "Error while processing external task",
                stackTraceToString(e),
                Math.max(remainingRetries, 0),
                failureRetryTimeoutMs()
        );
    }

    private static String stackTraceToString(Throwable throwable) {
        StringWriter stringWriter = new StringWriter();
        PrintWriter printWriter = new PrintWriter(stringWriter);
        throwable.printStackTrace(printWriter);
        printWriter.flush();
        return stringWriter.toString();
    }

    /** What the engine is told once the work is done. */
    public sealed interface Outcome {

        void reportTo(ExternalTask externalTask, ExternalTaskService externalTaskService);

        static Outcome completed() {
            return new Completed(Map.of());
        }

        static Outcome completed(Map<String, Object> variables) {
            return new Completed(variables);
        }

        static Outcome bpmnError(String errorCode, String errorMessage) {
            return new BpmnError(errorCode, errorMessage);
        }

        /** Completes the task, with the output variables the process continues with. */
        record Completed(Map<String, Object> variables) implements Outcome {
            @Override
            public void reportTo(ExternalTask externalTask, ExternalTaskService externalTaskService) {
                externalTaskService.complete(externalTask, variables);
            }
        }

        /** Raises a BPMN error, caught by a boundary event of the task. */
        record BpmnError(String errorCode, String errorMessage) implements Outcome {
            @Override
            public void reportTo(ExternalTask externalTask, ExternalTaskService externalTaskService) {
                externalTaskService.handleBpmnError(externalTask, errorCode, errorMessage);
            }
        }
    }
}
