package io.miragon.blueprint.adapter.process;

import static org.awaitility.Awaitility.await;

import dev.bpmcrafters.processengineapi.CommonRestrictions;
import dev.bpmcrafters.processengineapi.task.TaskInformation;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestAssertApi;
import dev.bpmcrafters.processengineapi.testing.config.ProcessTestPollingConfiguration;
import io.camunda.client.CamundaClient;
import io.camunda.client.api.search.enums.ElementInstanceState;
import io.camunda.client.api.search.enums.ProcessInstanceState;
import io.camunda.client.api.search.response.ElementInstance;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Predicate;

/**
 * Process assertions through the search API, after the library's {@code C8AssertApi}, which is internal. The search
 * API is eventually consistent, so every assertion polls until it holds or the timeout ends.
 */
public class CamundaProcessTestAssertApi implements ProcessTestAssertApi {

    private final CamundaClient client;
    private final CamundaProcessTestQueryApi query;
    private final ProcessTestPollingConfiguration polling;

    CamundaProcessTestAssertApi(CamundaClient client, CamundaProcessTestQueryApi query, ProcessTestPollingConfiguration polling) {
        this.client = client;
        this.query = query;
        this.polling = polling;
    }

    @Override
    public Set<String> getSupportedRestrictions() {
        return query.getSupportedRestrictions();
    }

    @Override
    public TaskInformation processWaitsInUserTask(
        String instanceId, String taskDescriptionKey, Map<String, String> restrictions, Predicate<TaskInformation> predicate) {
        Map<String, String> ofInstance = new HashMap<>(restrictions);
        ofInstance.put(CommonRestrictions.PROCESS_INSTANCE_ID, instanceId);
        return eventually(() -> exactlyOne(query.findUserTasks(taskDescriptionKey, ofInstance, predicate)));
    }

    @Override
    public void processWaitsInElement(String instanceId, String elementId, Map<String, String> restrictions) {
        eventually(() -> {
            List<ElementInstance> active = client.newElementInstanceSearchRequest()
                .filter(filter -> filter.processInstanceKey(Long.parseLong(instanceId)).elementId(elementId).state(ElementInstanceState.ACTIVE))
                .send()
                .join()
                .items();
            require(!active.isEmpty(), "Process " + instanceId + " is not waiting in " + elementId);
            return active;
        });
    }

    @Override
    public TaskInformation userTaskIsSelected(
        String taskDescriptionKey, Map<String, String> restrictions, Predicate<TaskInformation> predicate) {
        return eventually(() -> exactlyOne(query.findUserTasks(taskDescriptionKey, restrictions, predicate)));
    }

    @Override
    public TaskInformation externalTaskIsSelected(
        String taskDescriptionKey, Map<String, String> restrictions, Predicate<TaskInformation> predicate) {
        return exactlyOne(query.findExternalTasks(taskDescriptionKey, restrictions, predicate));
    }

    @Override
    public void processHasPassed(String instanceId, Map<String, String> restrictions, String... elementIds) {
        eventually(() -> {
            List<String> passed = passedElementIds(instanceId);
            require(passed.containsAll(Arrays.asList(elementIds)),
                "Expected " + Arrays.toString(elementIds) + " to be passed, actually passed: " + passed);
            return passed;
        });
    }

    @Override
    public void processHasPassedInOrder(String instanceId, Map<String, String> restrictions, String... elementIds) {
        eventually(() -> {
            List<String> passed = passedElementIds(instanceId);
            require(containsInOrder(passed, Arrays.asList(elementIds)),
                "Expected " + Arrays.toString(elementIds) + " to be passed in order, actually passed: " + passed);
            return passed;
        });
    }

    @Override
    public void processHasNotPassed(String instanceId, Map<String, String> restrictions, String... elementIds) {
        List<String> passed = passedElementIds(instanceId);
        require(Arrays.stream(elementIds).noneMatch(passed::contains),
            "Expected " + Arrays.toString(elementIds) + " not to be passed, actually passed: " + passed);
    }

    @Override
    public void processIsFinished(String instanceId, Map<String, String> restrictions) {
        eventually(() -> {
            boolean completed = !client.newProcessInstanceSearchRequest()
                .filter(filter -> filter.processInstanceKey(Long.parseLong(instanceId)).state(ProcessInstanceState.COMPLETED))
                .send()
                .join()
                .items()
                .isEmpty();
            require(completed, "Process " + instanceId + " is not finished");
            return completed;
        });
    }

    @Override
    public void processHasIncidents(String instanceId, Map<String, String> restrictions) {
        eventually(() -> {
            boolean hasIncidents = !client.newIncidentSearchRequest()
                .filter(filter -> filter.processInstanceKey(Long.parseLong(instanceId)))
                .send()
                .join()
                .items()
                .isEmpty();
            require(hasIncidents, "Process " + instanceId + " has no incidents");
            return hasIncidents;
        });
    }

    private List<String> passedElementIds(String instanceId) {
        return client.newElementInstanceSearchRequest()
            .filter(filter -> filter.processInstanceKey(Long.parseLong(instanceId)))
            .send()
            .join()
            .items()
            .stream()
            .sorted(Comparator.comparing(ElementInstance::getStartDate))
            .map(ElementInstance::getElementId)
            .toList();
    }

    private <T> T eventually(Callable<T> block) {
        return await()
            .pollInterval(polling.getPollInterval())
            .atMost(polling.getTimeout())
            .ignoreExceptionsInstanceOf(IllegalArgumentException.class)
            .until(block, result -> true);
    }

    private static TaskInformation exactlyOne(List<TaskInformation> tasks) {
        require(tasks.size() == 1, "Expected exactly one task but found " + tasks.size() + ": " + tasks);
        return tasks.getFirst();
    }

    private static boolean containsInOrder(List<String> passed, List<String> expected) {
        int searchFrom = 0;
        for (String element : expected) {
            int offset = passed.subList(searchFrom, passed.size()).indexOf(element);
            if (offset < 0) {
                return false;
            }
            searchFrom += offset + 1;
        }
        return true;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
