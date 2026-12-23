package io.miragon.blueprint.adapter.process;

import org.cibseven.bpm.client.task.ExternalTask;
import org.cibseven.bpm.client.task.ExternalTaskService;
import org.cibseven.bpm.engine.ProcessEngine;

import java.util.Map;

/** The client's task service, answered by the engine's Java API instead of {@code /engine-rest}. */
class EngineTaskService implements ExternalTaskService {

    private final ProcessEngine engine;

    private final String workerId;

    EngineTaskService(ProcessEngine engine, String workerId) {
        this.engine = engine;
        this.workerId = workerId;
    }

    @Override
    public void lock(String externalTaskId, long lockDuration) {
        engine.getExternalTaskService().lock(externalTaskId, workerId, lockDuration);
    }

    @Override
    public void lock(ExternalTask externalTask, long lockDuration) {
        lock(externalTask.getId(), lockDuration);
    }

    @Override
    public void unlock(ExternalTask externalTask) {
        engine.getExternalTaskService().unlock(externalTask.getId());
    }

    @Override
    public void extendLock(ExternalTask externalTask, long newDuration) {
        extendLock(externalTask.getId(), newDuration);
    }

    @Override
    public void extendLock(String externalTaskId, long newDuration) {
        engine.getExternalTaskService().extendLock(externalTaskId, workerId, newDuration);
    }

    @Override
    public void setVariables(String processInstanceId, Map<String, Object> variables) {
        engine.getRuntimeService().setVariables(processInstanceId, variables);
    }

    @Override
    public void setVariables(ExternalTask externalTask, Map<String, Object> variables) {
        setVariables(externalTask.getProcessInstanceId(), variables);
    }

    @Override
    public void complete(ExternalTask externalTask) {
        complete(externalTask.getId(), null, null);
    }

    @Override
    public void complete(ExternalTask externalTask, Map<String, Object> variables) {
        complete(externalTask.getId(), variables, null);
    }

    @Override
    public void complete(ExternalTask externalTask, Map<String, Object> variables, Map<String, Object> localVariables) {
        complete(externalTask.getId(), variables, localVariables);
    }

    @Override
    public void complete(String externalTaskId, Map<String, Object> variables, Map<String, Object> localVariables) {
        engine.getExternalTaskService().complete(externalTaskId, workerId, variables, localVariables);
    }

    @Override
    public void handleFailure(
            ExternalTask externalTask, String errorMessage, String errorDetails, int retries, long retryTimeout) {
        handleFailure(externalTask.getId(), errorMessage, errorDetails, retries, retryTimeout);
    }

    @Override
    public void handleFailure(
            String externalTaskId, String errorMessage, String errorDetails, int retries, long retryTimeout) {
        handleFailure(externalTaskId, errorMessage, errorDetails, retries, retryTimeout, null, null);
    }

    @Override
    public void handleFailure(
            String externalTaskId,
            String errorMessage,
            String errorDetails,
            int retries,
            long retryTimeout,
            Map<String, Object> variables,
            Map<String, Object> localVariables) {
        engine.getExternalTaskService().handleFailure(
                externalTaskId, workerId, errorMessage, errorDetails, retries, retryTimeout, variables, localVariables);
    }

    @Override
    public void handleBpmnError(ExternalTask externalTask, String errorCode) {
        handleBpmnError(externalTask, errorCode, null);
    }

    @Override
    public void handleBpmnError(ExternalTask externalTask, String errorCode, String errorMessage) {
        handleBpmnError(externalTask, errorCode, errorMessage, null);
    }

    @Override
    public void handleBpmnError(
            ExternalTask externalTask, String errorCode, String errorMessage, Map<String, Object> variables) {
        handleBpmnError(externalTask.getId(), errorCode, errorMessage, variables);
    }

    @Override
    public void handleBpmnError(
            String externalTaskId, String errorCode, String errorMessage, Map<String, Object> variables) {
        engine.getExternalTaskService().handleBpmnError(externalTaskId, workerId, errorCode, errorMessage, variables);
    }
}
