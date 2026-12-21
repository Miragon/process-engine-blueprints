package io.miragon.blueprint.adapter.process

import io.camunda.client.CamundaClient
import io.camunda.client.api.search.enums.UserTaskState
import io.miragon.blueprint.domain.leasing.ApplicationId
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility
import java.time.Duration

/**
 * Looks into the test cluster through the [CamundaClient], the way an operator would in Operate: it finds the
 * instances an application started, their variables, user tasks and incidents, and waits for them where the
 * engine works asynchronously.
 */
class ClusterSearch(private val camundaClient: CamundaClient) {

    fun orderCancellationsOf(processInstanceKey: Long): Int =
        camundaClient.newProcessInstanceSearchRequest()
            .filter {
                it.processDefinitionId(CancelBikeOrderProcessApi.PROCESS_ID.value)
                it.parentProcessInstanceKey(processInstanceKey)
            }
            .send()
            .join()
            .items()
            .size

    fun incidentsOf(processInstanceKey: Long): Int =
        camundaClient.newIncidentSearchRequest()
            .filter { it.processInstanceKey(processInstanceKey) }
            .send()
            .join()
            .items()
            .size

    fun awaitVariable(processInstanceKey: Long, name: String, value: String): List<Pair<String, String>> {
        var variables = emptyList<Pair<String, String>>()
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted {
                variables = camundaClient.newVariableSearchRequest()
                    .filter { it.processInstanceKey(processInstanceKey) }
                    .send()
                    .join()
                    .items()
                    .map { it.name to it.value }
                assertThat(variables).contains(name to value)
            }
        return variables
    }

    /**
     * The instance the application started. The start leaves through the outbox, so it takes a moment, and the cluster
     * keeps the instances of earlier tests: the instance is selected by the id of the application this test submitted,
     * which VanillaBP hands to the engine as the variable `applicationId`.
     */
    fun awaitProcessInstance(id: ApplicationId): Long {
        var instanceKey = 0L
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted {
                val instances = camundaClient.newProcessInstanceSearchRequest()
                    .filter {
                        it.processDefinitionId(BikeLeasingProcessProcessApi.PROCESS_ID.value)
                        // the engine keeps a text variable as JSON, and the filter compares that spelling
                        it.variables(mapOf("applicationId" to "\"${id.value}\""))
                    }
                    .send()
                    .join()
                    .items()
                assert(instances.size == 1) { "no bike-leasing process instance was started for ${id.value}" }
                instanceKey = instances.first().processInstanceKey
            }
        return instanceKey
    }

    /** The instance of the cancel-order process: the call activity starts it as a child of the application's instance. */
    fun awaitOrderCancellation(processInstanceKey: Long): Long {
        var instanceKey = 0L
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted {
                val instances = camundaClient.newProcessInstanceSearchRequest()
                    .filter {
                        it.processDefinitionId(CancelBikeOrderProcessApi.PROCESS_ID.value)
                        it.parentProcessInstanceKey(processInstanceKey)
                    }
                    .send()
                    .join()
                    .items()
                assert(instances.size == 1) { "the order cancellation was not started" }
                instanceKey = instances.first().processInstanceKey
            }
        return instanceKey
    }

    fun awaitUserTaskCreated(elementId: String, processInstanceKey: Long? = null) {
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted {
                val tasks = camundaClient.newUserTaskSearchRequest()
                    .filter {
                        it.elementId(elementId)
                        it.state(UserTaskState.CREATED)
                        if (processInstanceKey != null) it.processInstanceKey(processInstanceKey)
                    }
                    .send()
                    .join()
                    .items()
                assert(tasks.isNotEmpty()) { "user task '$elementId' was not created" }
            }
    }
}
