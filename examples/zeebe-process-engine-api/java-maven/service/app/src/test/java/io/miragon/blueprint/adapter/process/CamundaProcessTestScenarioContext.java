package io.miragon.blueprint.adapter.process;

import dev.bpmcrafters.processengineapi.adapter.c8.task.delivery.SubscribingServiceTaskDelivery;
import dev.bpmcrafters.processengineapi.impl.task.InMemSubscriptionRepository;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestAssertApi;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestCapabilities;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestContext;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestDiagnostics;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestPayloadApi;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestQueryApi;
import dev.bpmcrafters.processengineapi.testing.api.ProcessTestRuntimeApis;
import dev.bpmcrafters.processengineapi.testing.config.ProcessTestPollingConfiguration;
import io.camunda.client.CamundaClient;
import io.camunda.process.test.api.CamundaProcessTestContext;
import java.time.Duration;

/**
 * One scenario on the Camunda Process Test runtime: the adapter's APIs on a client of its own, the adapter's job
 * workers for the workers the test registers, and the runtime's clock. Closing it closes the client and with it the
 * job workers; the runtime belongs to the test class.
 */
public class CamundaProcessTestScenarioContext implements ProcessTestContext {

    private static final long RETRY_TIMEOUT_IN_SECONDS = 1;
    private static final long LOCK_DURATION_IN_SECONDS = 10;

    private final CamundaProcessTestContext camunda;
    private final CamundaClient client;
    private final ProcessTestPollingConfiguration polling =
        new ProcessTestPollingConfiguration(Duration.ofMillis(100), Duration.ofSeconds(15));
    private final CamundaProcessTestRuntimeApis runtimeApis;
    private final CamundaProcessTestQueryApi queryApi;
    private final SubscribingServiceTaskDelivery serviceTaskDelivery;

    CamundaProcessTestScenarioContext(CamundaProcessTestContext camunda, CamundaClient client, String workerId) {
        this.camunda = camunda;
        this.client = client;
        InMemSubscriptionRepository subscriptions = new InMemSubscriptionRepository();
        this.runtimeApis = new CamundaProcessTestRuntimeApis(client, subscriptions);
        this.queryApi = new CamundaProcessTestQueryApi(client);
        this.serviceTaskDelivery =
            new SubscribingServiceTaskDelivery(client, subscriptions, workerId, RETRY_TIMEOUT_IN_SECONDS, LOCK_DURATION_IN_SECONDS);
    }

    /** Opens a job worker for every worker registered so far. Zeebe pushes jobs, so this runs once, after the registration. */
    public void openJobWorkers() {
        serviceTaskDelivery.subscribe();
    }

    @Override
    public String qualifier() {
        return CamundaProcessTestInitializer.QUALIFIER;
    }

    @Override
    public ProcessTestRuntimeApis runtime() {
        return runtimeApis;
    }

    @Override
    public ProcessTestQueryApi query() {
        return queryApi;
    }

    @Override
    public ProcessTestAssertApi assertions() {
        return new CamundaProcessTestAssertApi(client, queryApi, polling);
    }

    @Override
    public ProcessTestPayloadApi payloads() {
        return new CamundaProcessTestPayloadApi(client);
    }

    @Override
    public ProcessTestCapabilities capabilities() {
        return new ProcessTestCapabilities() {
            @Override
            public boolean supportsTimeTravel() {
                return true;
            }

            @Override
            public void timePasses(Duration duration) {
                camunda.increaseTime(duration);
            }
        };
    }

    @Override
    public ProcessTestDiagnostics diagnostics() {
        return new ProcessTestDiagnostics(polling);
    }

    @Override
    public void close() {
        client.close();
    }
}
