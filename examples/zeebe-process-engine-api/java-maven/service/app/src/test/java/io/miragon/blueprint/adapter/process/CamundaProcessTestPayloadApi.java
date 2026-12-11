package io.miragon.blueprint.adapter.process;

import dev.bpmcrafters.processengineapi.testing.api.ProcessTestPayloadApi;
import io.camunda.client.CamundaClient;
import io.camunda.client.api.search.response.Variable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** Reads and changes process and task variables, after the library's {@code C8PayloadApi}, which is internal. */
public class CamundaProcessTestPayloadApi implements ProcessTestPayloadApi {

    private final CamundaClient client;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    CamundaProcessTestPayloadApi(CamundaClient client) {
        this.client = client;
    }

    @Override
    public void updateProcessPayload(String instanceId, Map<String, ?> payload) {
        client.newSetVariablesCommand(Long.parseLong(instanceId)).variables(payload).send().join();
    }

    @Override
    public Map<String, Object> getProcessPayload(String instanceId) {
        return decode(client.newVariableSearchRequest()
            .filter(filter -> filter.processInstanceKey(Long.parseLong(instanceId)))
            .withFullValues()
            .send()
            .join()
            .items());
    }

    @Override
    public Map<String, Object> getTaskPayload(String taskId) {
        return decode(client.newUserTaskEffectiveVariableSearchRequest(Long.parseLong(taskId))
            .withFullValues()
            .send()
            .join()
            .items());
    }

    private Map<String, Object> decode(List<Variable> variables) {
        Map<String, Object> payload = new HashMap<>();
        variables.forEach(variable -> payload.put(variable.getName(), jsonMapper.readValue(variable.getValue(), Object.class)));
        return payload;
    }
}
