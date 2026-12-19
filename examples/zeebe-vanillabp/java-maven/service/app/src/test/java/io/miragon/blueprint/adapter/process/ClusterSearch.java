package io.miragon.blueprint.adapter.process;

import static org.assertj.core.api.Assertions.assertThat;

import io.camunda.client.CamundaClient;
import io.camunda.client.api.search.enums.UserTaskState;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.awaitility.Awaitility;

/**
 * Looks into the test cluster through the {@link CamundaClient}, the way an operator would in Operate: it finds the
 * instances an application started, their variables, user tasks and incidents, and waits for them where the
 * engine works asynchronously.
 */
class ClusterSearch {

    private final CamundaClient camundaClient;

    ClusterSearch(CamundaClient camundaClient) {
        this.camundaClient = camundaClient;
    }

    int orderCancellationsOf(long processInstanceKey) {
        return camundaClient.newProcessInstanceSearchRequest()
                .filter(filter -> {
                    filter.processDefinitionId(CancelBikeOrderProcessApi.PROCESS_ID.getValue());
                    filter.parentProcessInstanceKey(processInstanceKey);
                })
                .send()
                .join()
                .items()
                .size();
    }

    int incidentsOf(long processInstanceKey) {
        return camundaClient.newIncidentSearchRequest()
                .filter(filter -> filter.processInstanceKey(processInstanceKey))
                .send()
                .join()
                .items()
                .size();
    }

    List<Map.Entry<String, String>> awaitVariable(long processInstanceKey, String name, String value) {
        AtomicReference<List<Map.Entry<String, String>>> variables = new AtomicReference<>(List.of());
        Awaitility.await()
                .atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> {
                    variables.set(camundaClient.newVariableSearchRequest()
                            .filter(filter -> filter.processInstanceKey(processInstanceKey))
                            .send()
                            .join()
                            .items()
                            .stream()
                            .map(variable -> Map.entry(variable.getName(), variable.getValue()))
                            .toList());
                    assertThat(variables.get()).contains(Map.entry(name, value));
                });
        return variables.get();
    }

    /**
     * The instance the application started. The start leaves through the outbox, so it takes a moment, and the cluster
     * keeps the instances of earlier tests: the instance is selected by the id of the application this test submitted,
     * which VanillaBP hands to the engine as the variable {@code applicationId}.
     */
    long awaitProcessInstance(ApplicationId id) {
        AtomicLong instanceKey = new AtomicLong();
        Awaitility.await()
                .atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> {
                    var instances = camundaClient.newProcessInstanceSearchRequest()
                            .filter(filter -> {
                                filter.processDefinitionId(BikeLeasingProcessProcessApi.PROCESS_ID.getValue());
                                // the engine keeps a text variable as JSON, and the filter compares that spelling
                                filter.variables(Map.of("applicationId", "\"" + id.value() + "\""));
                            })
                            .send()
                            .join()
                            .items();
                    assertThat(instances).as("no bike-leasing process instance was started for " + id.value()).hasSize(1);
                    instanceKey.set(instances.getFirst().getProcessInstanceKey());
                });
        return instanceKey.get();
    }

    /** The instance of the cancel-order process: the call activity starts it as a child of the application's instance. */
    long awaitOrderCancellation(long processInstanceKey) {
        AtomicLong instanceKey = new AtomicLong();
        Awaitility.await()
                .atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> {
                    var instances = camundaClient.newProcessInstanceSearchRequest()
                            .filter(filter -> {
                                filter.processDefinitionId(CancelBikeOrderProcessApi.PROCESS_ID.getValue());
                                filter.parentProcessInstanceKey(processInstanceKey);
                            })
                            .send()
                            .join()
                            .items();
                    assertThat(instances).as("the order cancellation was not started").hasSize(1);
                    instanceKey.set(instances.getFirst().getProcessInstanceKey());
                });
        return instanceKey.get();
    }

    void awaitUserTaskCreated(String elementId, Long processInstanceKey) {
        Awaitility.await()
                .atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> {
                    var tasks = camundaClient.newUserTaskSearchRequest()
                            .filter(filter -> {
                                filter.elementId(elementId);
                                filter.state(UserTaskState.CREATED);
                                if (processInstanceKey != null) {
                                    filter.processInstanceKey(processInstanceKey);
                                }
                            })
                            .send()
                            .join()
                            .items();
                    assertThat(tasks).as("user task '" + elementId + "' was not created").isNotEmpty();
                });
    }
}
