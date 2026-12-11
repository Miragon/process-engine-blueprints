package io.miragon.blueprint.adapter.process

import dev.bpmcrafters.processengineapi.CommonRestrictions
import dev.bpmcrafters.processengineapi.adapter.c8.task.delivery.toTaskInformation
import dev.bpmcrafters.processengineapi.process.ProcessInformation
import dev.bpmcrafters.processengineapi.task.TaskInformation
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestQueryApi
import io.camunda.client.CamundaClient
import io.camunda.client.api.search.enums.UserTaskState
import io.camunda.client.api.search.response.UserTask
import java.util.function.Predicate

/**
 * Finds the open user tasks and the process information through the search API, after the library's
 * `C8QueryApi`, which is internal. External tasks are left to the application's workers.
 */
class CamundaProcessTestQueryApi(private val client: CamundaClient) : ProcessTestQueryApi {

    override fun getSupportedRestrictions() = SUPPORTED_RESTRICTIONS

    override fun findUserTasks(
        taskDescriptionKey: String?,
        restrictions: Map<String, String>,
        predicate: Predicate<TaskInformation>?,
    ): List<TaskInformation> {
        ensureSupported(restrictions)
        return client.newUserTaskSearchRequest()
            .filter { it.state(UserTaskState.CREATED) }
            .send()
            .join()
            .items()
            .filter { taskDescriptionKey == null || it.elementId == taskDescriptionKey || it.userTaskKey.toString() == taskDescriptionKey }
            .filter { it.matches(restrictions) }
            .map { it.toTaskInformation(null) }
            .filter { predicate?.test(it) ?: true }
    }

    override fun findExternalTasks(
        taskDescriptionKey: String?,
        restrictions: Map<String, String>,
        predicate: Predicate<TaskInformation>?,
    ): List<TaskInformation> = throw UnsupportedOperationException("The application's workers take the service tasks.")

    override fun getProcessInformation(instanceId: String): ProcessInformation? =
        client.newProcessInstanceSearchRequest()
            .filter { it.processInstanceKey(instanceId.toLong()) }
            .send()
            .join()
            .items()
            .singleOrNull()
            ?.let { ProcessInformation(it.processInstanceKey.toString(), mapOf(CommonRestrictions.PROCESS_DEFINITION_ID to it.processDefinitionKey.toString())) }

    private fun UserTask.matches(restrictions: Map<String, String>) =
        restrictions.all { (key, value) ->
            when (key) {
                CommonRestrictions.PROCESS_INSTANCE_ID -> processInstanceKey.toString() == value
                CommonRestrictions.PROCESS_DEFINITION_KEY -> bpmnProcessId == value
                CommonRestrictions.ACTIVITY_ID -> elementId == value
                else -> false
            }
        }

    private companion object {
        val SUPPORTED_RESTRICTIONS =
            setOf(CommonRestrictions.PROCESS_INSTANCE_ID, CommonRestrictions.PROCESS_DEFINITION_KEY, CommonRestrictions.ACTIVITY_ID)
    }
}
