package io.miragon.blueprint.adapter.process

import dev.bpmcrafters.processengineapi.CommonRestrictions
import dev.bpmcrafters.processengineapi.task.TaskInformation
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestAssertApi
import dev.bpmcrafters.processengineapi.testing.config.ProcessTestPollingConfiguration
import io.camunda.client.CamundaClient
import io.camunda.client.api.search.enums.ElementInstanceState
import io.camunda.client.api.search.enums.ProcessInstanceState
import org.awaitility.Awaitility.await
import java.util.function.Predicate

/**
 * Process assertions through the search API, after the library's `C8AssertApi`, which is internal. The search
 * API is eventually consistent, so every assertion polls until it holds or the timeout ends.
 */
class CamundaProcessTestAssertApi(
    private val client: CamundaClient,
    private val query: CamundaProcessTestQueryApi,
    private val polling: ProcessTestPollingConfiguration,
) : ProcessTestAssertApi {

    override fun getSupportedRestrictions() = query.getSupportedRestrictions()

    override fun processWaitsInUserTask(
        instanceId: String,
        taskDescriptionKey: String?,
        restrictions: Map<String, String>,
        predicate: Predicate<TaskInformation>?,
    ) = eventually { exactlyOne(query.findUserTasks(taskDescriptionKey, restrictions + (CommonRestrictions.PROCESS_INSTANCE_ID to instanceId), predicate)) }

    override fun processWaitsInElement(instanceId: String, elementId: String, restrictions: Map<String, String>) =
        eventually {
            val active =
                client.newElementInstanceSearchRequest()
                    .filter { it.processInstanceKey(instanceId.toLong()).elementId(elementId).state(ElementInstanceState.ACTIVE) }
                    .send()
                    .join()
                    .items()
            require(active.isNotEmpty()) { "Process $instanceId is not waiting in $elementId" }
        }

    override fun userTaskIsSelected(taskDescriptionKey: String?, restrictions: Map<String, String>, predicate: Predicate<TaskInformation>?) =
        eventually { exactlyOne(query.findUserTasks(taskDescriptionKey, restrictions, predicate)) }

    override fun externalTaskIsSelected(taskDescriptionKey: String?, restrictions: Map<String, String>, predicate: Predicate<TaskInformation>?) =
        exactlyOne(query.findExternalTasks(taskDescriptionKey, restrictions, predicate))

    override fun processHasPassed(instanceId: String, restrictions: Map<String, String>, vararg elementIds: String) =
        eventually {
            val passed = passedElementIds(instanceId)
            require(elementIds.all { it in passed }) { "Expected ${elementIds.toList()} to be passed, actually passed: $passed" }
        }

    override fun processHasPassedInOrder(instanceId: String, restrictions: Map<String, String>, vararg elementIds: String) =
        eventually {
            val passed = passedElementIds(instanceId)
            require(passed.containsInOrder(elementIds.toList())) { "Expected ${elementIds.toList()} to be passed in order, actually passed: $passed" }
        }

    override fun processHasNotPassed(instanceId: String, restrictions: Map<String, String>, vararg elementIds: String) {
        val passed = passedElementIds(instanceId)
        require(elementIds.none { it in passed }) { "Expected ${elementIds.toList()} not to be passed, actually passed: $passed" }
    }

    override fun processIsFinished(instanceId: String, restrictions: Map<String, String>) =
        eventually {
            val completed =
                client.newProcessInstanceSearchRequest()
                    .filter { it.processInstanceKey(instanceId.toLong()).state(ProcessInstanceState.COMPLETED) }
                    .send()
                    .join()
                    .items()
            require(completed.isNotEmpty()) { "Process $instanceId is not finished" }
        }

    override fun processHasIncidents(instanceId: String, restrictions: Map<String, String>) =
        eventually {
            val incidents = client.newIncidentSearchRequest().filter { it.processInstanceKey(instanceId.toLong()) }.send().join().items()
            require(incidents.isNotEmpty()) { "Process $instanceId has no incidents" }
        }

    private fun passedElementIds(instanceId: String): List<String> =
        client.newElementInstanceSearchRequest()
            .filter { it.processInstanceKey(instanceId.toLong()) }
            .send()
            .join()
            .items()
            .sortedBy { it.startDate }
            .map { it.elementId }

    private fun <T> eventually(block: () -> T): T =
        await()
            .pollInterval(polling.pollInterval)
            .atMost(polling.timeout)
            .ignoreExceptionsInstanceOf(IllegalArgumentException::class.java)
            .until(block) { true }

    private fun exactlyOne(tasks: List<TaskInformation>): TaskInformation =
        requireNotNull(tasks.singleOrNull()) { "Expected exactly one task but found ${tasks.size}: $tasks" }

    private fun List<String>.containsInOrder(expected: List<String>): Boolean {
        var searchFrom = 0
        return expected.all { element ->
            val offset = subList(searchFrom, size).indexOf(element)
            searchFrom += offset + 1
            offset >= 0
        }
    }
}
