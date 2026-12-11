package io.miragon.blueprint.adapter.process

import dev.bpmcrafters.processengineapi.testing.bootstrap.ProcessTestInitializationRequest
import dev.bpmcrafters.processengineapi.testing.bootstrap.ProcessTestInitializer

/**
 * Runs each scenario on the runtime Camunda Process Test shares across the test class, with a client of its
 * own. The library's `c8` initializer cannot be used here: it starts a container per scenario, delivers no
 * service tasks to workers and keeps its context, query and assert classes internal.
 */
class CamundaProcessTestInitializer : ProcessTestInitializer {

    override fun qualifier() = QUALIFIER

    override fun initialize(request: ProcessTestInitializationRequest): CamundaProcessTestScenarioContext {
        val camunda = CamundaProcessTestBridge.processTestContext(request.testClass)
        return CamundaProcessTestScenarioContext(camunda, camunda.createClient(), "process-test-${request.testClass.simpleName}")
    }

    companion object {
        const val QUALIFIER = "c8-camunda-process-test"
    }
}
