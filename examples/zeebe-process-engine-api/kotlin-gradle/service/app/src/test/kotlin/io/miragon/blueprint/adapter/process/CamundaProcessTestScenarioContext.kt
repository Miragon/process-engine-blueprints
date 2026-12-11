package io.miragon.blueprint.adapter.process

import dev.bpmcrafters.processengineapi.adapter.c8.task.delivery.SubscribingServiceTaskDelivery
import dev.bpmcrafters.processengineapi.impl.task.InMemSubscriptionRepository
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestAssertApi
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestCapabilities
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestContext
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestDiagnostics
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestPayloadApi
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestQueryApi
import dev.bpmcrafters.processengineapi.testing.config.ProcessTestPollingConfiguration
import io.camunda.client.CamundaClient
import io.camunda.process.test.api.CamundaProcessTestContext
import java.time.Duration

/**
 * One scenario on the Camunda Process Test runtime: the adapter's APIs on a client of its own, the adapter's job
 * workers for the workers the test registers, and the runtime's clock. Closing it closes the client and with it
 * the job workers; the runtime belongs to the test class.
 */
class CamundaProcessTestScenarioContext(
    private val camunda: CamundaProcessTestContext,
    private val client: CamundaClient,
    workerId: String,
) : ProcessTestContext {

    private val subscriptions = InMemSubscriptionRepository()
    private val polling = ProcessTestPollingConfiguration(Duration.ofMillis(POLL_INTERVAL_MILLIS), Duration.ofSeconds(TIMEOUT_SECONDS))
    private val runtimeApis = CamundaProcessTestRuntimeApis(client, subscriptions)
    private val queryApi = CamundaProcessTestQueryApi(client)
    private val serviceTaskDelivery =
        SubscribingServiceTaskDelivery(client, subscriptions, workerId, RETRY_TIMEOUT_IN_SECONDS, LOCK_DURATION_IN_SECONDS)

    /** Opens a job worker for every worker registered so far. Zeebe pushes jobs, so this runs once, after the registration. */
    fun openJobWorkers() = serviceTaskDelivery.subscribe()

    override fun qualifier() = CamundaProcessTestInitializer.QUALIFIER

    override fun runtime() = runtimeApis

    override fun query(): ProcessTestQueryApi = queryApi

    override fun assertions(): ProcessTestAssertApi = CamundaProcessTestAssertApi(client, queryApi, polling)

    override fun payloads(): ProcessTestPayloadApi = CamundaProcessTestPayloadApi(client)

    override fun capabilities(): ProcessTestCapabilities =
        object : ProcessTestCapabilities {
            override fun supportsTimeTravel() = true

            override fun timePasses(duration: Duration) = camunda.increaseTime(duration)
        }

    override fun diagnostics() = ProcessTestDiagnostics(polling)

    override fun close() = client.close()

    private companion object {
        const val POLL_INTERVAL_MILLIS = 100L
        const val TIMEOUT_SECONDS = 15L
        const val RETRY_TIMEOUT_IN_SECONDS = 1L
        const val LOCK_DURATION_IN_SECONDS = 10L
    }
}
