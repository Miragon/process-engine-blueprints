package io.miragon.blueprint.adapter.process

import org.cibseven.bpm.client.task.ExternalTask
import org.cibseven.bpm.client.task.ExternalTaskService
import org.cibseven.bpm.engine.ProcessEngine

/** The client's task service, answered by the engine's Java API instead of `/engine-rest`. */
internal class EngineTaskService(
    private val engine: ProcessEngine,
    private val workerId: String,
) : ExternalTaskService {

    private val tasks = engine.externalTaskService

    override fun lock(externalTaskId: String, lockDuration: Long) = tasks.lock(externalTaskId, workerId, lockDuration)

    override fun lock(externalTask: ExternalTask, lockDuration: Long) = lock(externalTask.id, lockDuration)

    override fun unlock(externalTask: ExternalTask) = tasks.unlock(externalTask.id)

    override fun extendLock(externalTask: ExternalTask, newDuration: Long) = extendLock(externalTask.id, newDuration)

    override fun extendLock(externalTaskId: String, newDuration: Long) = tasks.extendLock(externalTaskId, workerId, newDuration)

    override fun setVariables(processInstanceId: String, variables: Map<String, Any>) =
        engine.runtimeService.setVariables(processInstanceId, variables)

    override fun setVariables(externalTask: ExternalTask, variables: Map<String, Any>) =
        setVariables(externalTask.processInstanceId, variables)

    override fun complete(externalTask: ExternalTask) = complete(externalTask.id, null, null)

    override fun complete(externalTask: ExternalTask, variables: Map<String, Any>?) = complete(externalTask.id, variables, null)

    override fun complete(externalTask: ExternalTask, variables: Map<String, Any>?, localVariables: Map<String, Any>?) =
        complete(externalTask.id, variables, localVariables)

    override fun complete(externalTaskId: String, variables: Map<String, Any>?, localVariables: Map<String, Any>?) =
        tasks.complete(externalTaskId, workerId, variables, localVariables)

    override fun handleFailure(externalTask: ExternalTask, errorMessage: String?, errorDetails: String?, retries: Int, retryTimeout: Long) =
        handleFailure(externalTask.id, errorMessage, errorDetails, retries, retryTimeout)

    override fun handleFailure(externalTaskId: String, errorMessage: String?, errorDetails: String?, retries: Int, retryTimeout: Long) =
        handleFailure(externalTaskId, errorMessage, errorDetails, retries, retryTimeout, null, null)

    override fun handleFailure(
        externalTaskId: String,
        errorMessage: String?,
        errorDetails: String?,
        retries: Int,
        retryTimeout: Long,
        variables: Map<String, Any>?,
        localVariables: Map<String, Any>?,
    ) = tasks.handleFailure(externalTaskId, workerId, errorMessage, errorDetails, retries, retryTimeout, variables, localVariables)

    override fun handleBpmnError(externalTask: ExternalTask, errorCode: String) = handleBpmnError(externalTask, errorCode, null)

    override fun handleBpmnError(externalTask: ExternalTask, errorCode: String, errorMessage: String?) =
        handleBpmnError(externalTask, errorCode, errorMessage, null)

    override fun handleBpmnError(externalTask: ExternalTask, errorCode: String, errorMessage: String?, variables: Map<String, Any>?) =
        handleBpmnError(externalTask.id, errorCode, errorMessage, variables)

    override fun handleBpmnError(externalTaskId: String, errorCode: String, errorMessage: String?, variables: Map<String, Any>?) =
        tasks.handleBpmnError(externalTaskId, workerId, errorCode, errorMessage, variables)
}
