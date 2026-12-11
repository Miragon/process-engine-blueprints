package io.miragon.blueprint.adapter.process;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.assertj.core.api.Condition;
import org.cibseven.community.process_test_coverage.core.model.DefaultCollector;
import org.cibseven.community.process_test_coverage.engine.platform7.ExecutionContextModelProvider;
import org.cibseven.community.process_test_coverage.junit5.common.ProcessEngineCoverageExtensionHelper;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.AfterTestExecutionCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeTestExecutionCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Process Test Coverage for a test class whose scenarios each run on an engine of their own: one collector per
 * class, which {@link StandaloneEngineProcessTestInitializer} hands to every engine, and the coverage extension's
 * own helper for the runs, the report and the minimum. The minimum is the system property
 * {@code org.cibseven.community.process_test_coverage.ASSERT_AT_LEAST} of the test run.
 */
public class ProcessTestCoverageExtension
    implements BeforeAllCallback, AfterAllCallback, BeforeTestExecutionCallback, AfterTestExecutionCallback {

    private static final String MINIMUM_COVERAGE_PROPERTY = "org.cibseven.community.process_test_coverage.ASSERT_AT_LEAST";
    private static final Map<Class<?>, DefaultCollector> COLLECTORS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, ProcessEngineCoverageExtensionHelper> HELPERS = new ConcurrentHashMap<>();

    /** The collector of {@code testClass}, shared by the engines of all its scenarios. */
    static DefaultCollector collector(Class<?> testClass) {
        return COLLECTORS.computeIfAbsent(testClass, ignored -> new DefaultCollector(new ExecutionContextModelProvider()));
    }

    @Override
    public void beforeAll(ExtensionContext context) {
        helper(context).beforeAll(context);
    }

    @Override
    public void beforeTestExecution(ExtensionContext context) {
        helper(context).beforeTestExecution(context);
    }

    @Override
    public void afterTestExecution(ExtensionContext context) {
        helper(context).afterTestExecution(context);
    }

    @Override
    public void afterAll(ExtensionContext context) {
        helper(context).afterAll(context);
    }

    private static ProcessEngineCoverageExtensionHelper helper(ExtensionContext context) {
        return HELPERS.computeIfAbsent(context.getRequiredTestClass(), testClass ->
            new ProcessEngineCoverageExtensionHelper(
                collector(testClass), false, true, List.of(), minimumCoverageConditions(), new HashMap<>(), null));
    }

    private static List<Condition<Double>> minimumCoverageConditions() {
        List<Condition<Double>> conditions = new ArrayList<>();
        String minimum = System.getProperty(MINIMUM_COVERAGE_PROPERTY);
        if (minimum != null) {
            double atLeast = Double.parseDouble(minimum);
            conditions.add(new Condition<>(ratio -> ratio >= atLeast, "matches if the coverage ratio is at least " + atLeast));
        }
        return conditions;
    }
}
