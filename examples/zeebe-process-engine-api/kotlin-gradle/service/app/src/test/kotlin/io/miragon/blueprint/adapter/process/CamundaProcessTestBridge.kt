package io.miragon.blueprint.adapter.process

import io.camunda.process.test.api.CamundaProcessTestContext
import io.camunda.process.test.api.CamundaProcessTestExtension
import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.ExtensionContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Hands the runtime that `@CamundaProcessTest` starts for a test class to [CamundaProcessTestInitializer]:
 * process-engine-api-testing asks its initializer for a context without the JUnit context, where Camunda
 * Process Test keeps its own. Register it after `@CamundaProcessTest`, which fills the store in its `beforeAll`.
 */
class CamundaProcessTestBridge : BeforeAllCallback {

    override fun beforeAll(context: ExtensionContext) {
        val processTestContext =
            context.getStore(CamundaProcessTestExtension.NAMESPACE)
                .get(CamundaProcessTestExtension.STORE_KEY_CONTEXT, CamundaProcessTestContext::class.java)
        contexts[context.requiredTestClass] =
            checkNotNull(processTestContext) { "No Camunda Process Test runtime: annotate the class with @CamundaProcessTest first." }
    }

    companion object {
        private val contexts = ConcurrentHashMap<Class<*>, CamundaProcessTestContext>()

        fun processTestContext(testClass: Class<*>): CamundaProcessTestContext =
            checkNotNull(contexts[testClass]) { "${testClass.name} is not extended with CamundaProcessTestBridge." }
    }
}
