package io.miragon.blueprint.adapter.process;

import dev.bpmcrafters.processengineapi.testing.bootstrap.ProcessTestInitializationRequest;
import dev.bpmcrafters.processengineapi.testing.bootstrap.ProcessTestInitializer;
import io.camunda.process.test.api.CamundaProcessTestContext;

/**
 * Runs each scenario on the runtime Camunda Process Test shares across the test class, with a client of its own.
 * The library's {@code c8} initializer cannot be used here: it starts a container per scenario, delivers no service
 * tasks to workers and keeps its context, query and assert classes internal.
 */
public class CamundaProcessTestInitializer implements ProcessTestInitializer {

    public static final String QUALIFIER = "c8-camunda-process-test";

    @Override
    public String qualifier() {
        return QUALIFIER;
    }

    @Override
    public CamundaProcessTestScenarioContext initialize(ProcessTestInitializationRequest request) {
        CamundaProcessTestContext camunda = CamundaProcessTestBridge.processTestContext(request.getTestClass());
        return new CamundaProcessTestScenarioContext(
            camunda, camunda.createClient(), "process-test-" + request.getTestClass().getSimpleName());
    }
}
