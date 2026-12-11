package io.miragon.blueprint.adapter.process;

import static dev.bpmcrafters.processengineapi.adapter.c8.task.delivery.TaskInformationExtensionsKt.toTaskInformation;

import dev.bpmcrafters.processengineapi.CommonRestrictions;
import dev.bpmcrafters.processengineapi.process.ProcessInformation;
import dev.bpmcrafters.processengineapi.task.TaskInformation;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestQueryApi;
import io.camunda.client.CamundaClient;
import io.camunda.client.api.search.enums.UserTaskState;
import io.camunda.client.api.search.response.UserTask;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Finds the open user tasks and the process information through the search API, after the library's
 * {@code C8QueryApi}, which is internal. External tasks are left to the application's workers.
 */
public class CamundaProcessTestQueryApi implements ProcessTestQueryApi {

    private static final Set<String> SUPPORTED_RESTRICTIONS = Set.of(
        CommonRestrictions.PROCESS_INSTANCE_ID, CommonRestrictions.PROCESS_DEFINITION_KEY, CommonRestrictions.ACTIVITY_ID);

    private final CamundaClient client;

    CamundaProcessTestQueryApi(CamundaClient client) {
        this.client = client;
    }

    @Override
    public Set<String> getSupportedRestrictions() {
        return SUPPORTED_RESTRICTIONS;
    }

    @Override
    public List<TaskInformation> findUserTasks(
        String taskDescriptionKey, Map<String, String> restrictions, Predicate<TaskInformation> predicate) {
        ensureSupported(restrictions);
        return client.newUserTaskSearchRequest()
            .filter(filter -> filter.state(UserTaskState.CREATED))
            .send()
            .join()
            .items()
            .stream()
            .filter(task -> taskDescriptionKey == null
                || task.getElementId().equals(taskDescriptionKey)
                || task.getUserTaskKey().toString().equals(taskDescriptionKey))
            .filter(task -> matches(task, restrictions))
            .map(task -> toTaskInformation(task, null))
            .filter(task -> predicate == null || predicate.test(task))
            .toList();
    }

    @Override
    public List<TaskInformation> findExternalTasks(
        String taskDescriptionKey, Map<String, String> restrictions, Predicate<TaskInformation> predicate) {
        throw new UnsupportedOperationException("The application's workers take the service tasks.");
    }

    @Override
    public ProcessInformation getProcessInformation(String instanceId) {
        return client.newProcessInstanceSearchRequest()
            .filter(filter -> filter.processInstanceKey(Long.parseLong(instanceId)))
            .send()
            .join()
            .items()
            .stream()
            .findFirst()
            .map(instance -> new ProcessInformation(
                instance.getProcessInstanceKey().toString(),
                Map.of(CommonRestrictions.PROCESS_DEFINITION_ID, instance.getProcessDefinitionKey().toString())))
            .orElse(null);
    }

    private static boolean matches(UserTask task, Map<String, String> restrictions) {
        return restrictions.entrySet().stream().allMatch(restriction -> switch (restriction.getKey()) {
            case CommonRestrictions.PROCESS_INSTANCE_ID -> task.getProcessInstanceKey().toString().equals(restriction.getValue());
            case CommonRestrictions.PROCESS_DEFINITION_KEY -> task.getBpmnProcessId().equals(restriction.getValue());
            case CommonRestrictions.ACTIVITY_ID -> task.getElementId().equals(restriction.getValue());
            default -> false;
        });
    }
}
