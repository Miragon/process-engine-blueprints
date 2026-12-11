package io.miragon.blueprint.adapter.process

import dev.bpmcrafters.processengineapi.testing.api.ProcessTestPayloadApi
import io.camunda.client.CamundaClient
import tools.jackson.databind.json.JsonMapper

/** Reads and changes process and task variables, after the library's `C8PayloadApi`, which is internal. */
class CamundaProcessTestPayloadApi(private val client: CamundaClient) : ProcessTestPayloadApi {

    private val jsonMapper = JsonMapper.builder().build()

    override fun updateProcessPayload(instanceId: String, payload: Map<String, Any?>) {
        client.newSetVariablesCommand(instanceId.toLong()).variables(payload).send().join()
    }

    override fun getProcessPayload(instanceId: String): Map<String, Any?> =
        client.newVariableSearchRequest()
            .filter { it.processInstanceKey(instanceId.toLong()) }
            .withFullValues()
            .send()
            .join()
            .items()
            .associate { it.name to decode(it.value) }

    override fun getTaskPayload(taskId: String): Map<String, Any?> =
        client.newUserTaskEffectiveVariableSearchRequest(taskId.toLong())
            .withFullValues()
            .send()
            .join()
            .items()
            .associate { it.name to decode(it.value) }

    private fun decode(value: String): Any? = jsonMapper.readValue(value, Any::class.java)
}
