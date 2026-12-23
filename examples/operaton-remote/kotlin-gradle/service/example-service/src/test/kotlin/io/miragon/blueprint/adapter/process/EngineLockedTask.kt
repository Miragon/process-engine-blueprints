package io.miragon.blueprint.adapter.process

import org.operaton.bpm.client.task.ExternalTask
import org.operaton.bpm.engine.externaltask.LockedExternalTask
import org.operaton.bpm.engine.variable.VariableMap
import org.operaton.bpm.engine.variable.value.TypedValue
import java.util.Date

/** The client's view of a task, read from the task the engine locked. */
internal class EngineLockedTask(private val task: LockedExternalTask) : ExternalTask {
    private val variables: VariableMap = task.variables

    override fun getActivityId(): String = task.activityId
    override fun getActivityInstanceId(): String = task.activityInstanceId
    override fun getErrorMessage(): String? = task.errorMessage
    override fun getErrorDetails(): String? = task.errorDetails
    override fun getExecutionId(): String = task.executionId
    override fun getId(): String = task.id
    override fun getLockExpirationTime(): Date = task.lockExpirationTime
    override fun getCreateTime(): Date? = task.createTime
    override fun getProcessDefinitionId(): String = task.processDefinitionId
    override fun getProcessDefinitionKey(): String = task.processDefinitionKey
    override fun getProcessDefinitionVersionTag(): String? = task.processDefinitionVersionTag
    override fun getProcessInstanceId(): String = task.processInstanceId
    override fun getRetries(): Int? = task.retries
    override fun getWorkerId(): String = task.workerId
    override fun getTopicName(): String = task.topicName
    override fun getTenantId(): String? = task.tenantId
    override fun getPriority(): Long = task.priority
    override fun getBusinessKey(): String? = task.businessKey
    override fun getExtensionProperty(propertyKey: String): String? = task.extensionProperties[propertyKey]
    override fun getExtensionProperties(): Map<String, String> = task.extensionProperties

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any?> getVariable(variableName: String): T = variables[variableName] as T
    override fun <T : TypedValue> getVariableTyped(variableName: String): T? = variables.getValueTyped<T>(variableName)
    override fun <T : TypedValue> getVariableTyped(variableName: String, deserializeObjectValue: Boolean): T? =
        variables.getValueTyped<T>(variableName)
    override fun getAllVariables(): Map<String, Any?> = variables
    override fun getAllVariablesTyped(): VariableMap = variables
    override fun getAllVariablesTyped(deserializeObjectValues: Boolean): VariableMap = variables
}
