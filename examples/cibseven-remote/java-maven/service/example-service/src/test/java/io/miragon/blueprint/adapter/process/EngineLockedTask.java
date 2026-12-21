package io.miragon.blueprint.adapter.process;

import org.cibseven.bpm.client.task.ExternalTask;
import org.cibseven.bpm.engine.externaltask.LockedExternalTask;
import org.cibseven.bpm.engine.variable.VariableMap;
import org.cibseven.bpm.engine.variable.value.TypedValue;

import java.util.Date;
import java.util.Map;

/** The client's view of a task, read from the task the engine locked. */
class EngineLockedTask implements ExternalTask {

    private final LockedExternalTask task;

    private final VariableMap variables;

    EngineLockedTask(LockedExternalTask task) {
        this.task = task;
        this.variables = task.getVariables();
    }

    @Override
    public String getActivityId() {
        return task.getActivityId();
    }

    @Override
    public String getActivityInstanceId() {
        return task.getActivityInstanceId();
    }

    @Override
    public String getErrorMessage() {
        return task.getErrorMessage();
    }

    @Override
    public String getErrorDetails() {
        return task.getErrorDetails();
    }

    @Override
    public String getExecutionId() {
        return task.getExecutionId();
    }

    @Override
    public String getId() {
        return task.getId();
    }

    @Override
    public Date getLockExpirationTime() {
        return task.getLockExpirationTime();
    }

    @Override
    public Date getCreateTime() {
        return task.getCreateTime();
    }

    @Override
    public String getProcessDefinitionId() {
        return task.getProcessDefinitionId();
    }

    @Override
    public String getProcessDefinitionKey() {
        return task.getProcessDefinitionKey();
    }

    @Override
    public String getProcessDefinitionVersionTag() {
        return task.getProcessDefinitionVersionTag();
    }

    @Override
    public String getProcessInstanceId() {
        return task.getProcessInstanceId();
    }

    @Override
    public Integer getRetries() {
        return task.getRetries();
    }

    @Override
    public String getWorkerId() {
        return task.getWorkerId();
    }

    @Override
    public String getTopicName() {
        return task.getTopicName();
    }

    @Override
    public String getTenantId() {
        return task.getTenantId();
    }

    @Override
    public long getPriority() {
        return task.getPriority();
    }

    @Override
    public String getBusinessKey() {
        return task.getBusinessKey();
    }

    @Override
    public String getExtensionProperty(String propertyKey) {
        return task.getExtensionProperties().get(propertyKey);
    }

    @Override
    public Map<String, String> getExtensionProperties() {
        return task.getExtensionProperties();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getVariable(String variableName) {
        return (T) variables.get(variableName);
    }

    @Override
    public <T extends TypedValue> T getVariableTyped(String variableName) {
        return variables.getValueTyped(variableName);
    }

    @Override
    public <T extends TypedValue> T getVariableTyped(String variableName, boolean deserializeObjectValue) {
        return variables.getValueTyped(variableName);
    }

    @Override
    public Map<String, Object> getAllVariables() {
        return variables;
    }

    @Override
    public VariableMap getAllVariablesTyped() {
        return variables;
    }

    @Override
    public VariableMap getAllVariablesTyped(boolean deserializeObjectValues) {
        return variables;
    }
}
