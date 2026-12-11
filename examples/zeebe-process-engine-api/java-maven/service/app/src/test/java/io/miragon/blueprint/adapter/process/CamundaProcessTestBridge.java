package io.miragon.blueprint.adapter.process;

import io.camunda.process.test.api.CamundaProcessTestContext;
import io.camunda.process.test.api.CamundaProcessTestExtension;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Hands the runtime that {@code @CamundaProcessTest} starts for a test class to {@link CamundaProcessTestInitializer}:
 * process-engine-api-testing asks its initializer for a context without the JUnit context, where Camunda Process
 * Test keeps its own. Register it after {@code @CamundaProcessTest}, which fills the store in its {@code beforeAll}.
 */
public class CamundaProcessTestBridge implements BeforeAllCallback {

    private static final Map<Class<?>, CamundaProcessTestContext> CONTEXTS = new ConcurrentHashMap<>();

    static CamundaProcessTestContext processTestContext(Class<?> testClass) {
        CamundaProcessTestContext context = CONTEXTS.get(testClass);
        if (context == null) {
            throw new IllegalStateException(testClass.getName() + " is not extended with CamundaProcessTestBridge.");
        }
        return context;
    }

    @Override
    public void beforeAll(ExtensionContext context) {
        CamundaProcessTestContext processTestContext =
            context.getStore(CamundaProcessTestExtension.NAMESPACE)
                .get(CamundaProcessTestExtension.STORE_KEY_CONTEXT, CamundaProcessTestContext.class);
        if (processTestContext == null) {
            throw new IllegalStateException("No Camunda Process Test runtime: annotate the class with @CamundaProcessTest first.");
        }
        CONTEXTS.put(context.getRequiredTestClass(), processTestContext);
    }
}
