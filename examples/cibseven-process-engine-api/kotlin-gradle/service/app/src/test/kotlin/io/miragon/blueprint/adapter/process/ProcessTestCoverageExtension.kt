package io.miragon.blueprint.adapter.process

import org.assertj.core.api.Condition
import org.cibseven.community.process_test_coverage.core.model.DefaultCollector
import org.cibseven.community.process_test_coverage.engine.platform7.ExecutionContextModelProvider
import org.cibseven.community.process_test_coverage.junit5.common.ProcessEngineCoverageExtensionHelper
import org.junit.jupiter.api.extension.AfterAllCallback
import org.junit.jupiter.api.extension.AfterTestExecutionCallback
import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.BeforeTestExecutionCallback
import org.junit.jupiter.api.extension.ExtensionContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Process Test Coverage for a test class whose scenarios each run on an engine of their own: one collector per
 * class, which [StandaloneEngineProcessTestInitializer] hands to every engine, and the coverage extension's own
 * helper for the runs, the report and the minimum. The minimum is the system property
 * `org.cibseven.community.process_test_coverage.ASSERT_AT_LEAST` of the test run.
 */
class ProcessTestCoverageExtension :
    BeforeAllCallback,
    AfterAllCallback,
    BeforeTestExecutionCallback,
    AfterTestExecutionCallback {

    override fun beforeAll(context: ExtensionContext) = helper(context).beforeAll(context)

    override fun beforeTestExecution(context: ExtensionContext) = helper(context).beforeTestExecution(context)

    override fun afterTestExecution(context: ExtensionContext) = helper(context).afterTestExecution(context)

    override fun afterAll(context: ExtensionContext) = helper(context).afterAll(context)

    private fun helper(context: ExtensionContext) =
        helpers.getOrPut(context.requiredTestClass) {
            ProcessEngineCoverageExtensionHelper(
                coverageCollector = collector(context.requiredTestClass),
                classCoverageAssertionConditions = minimumCoverage()?.let { mutableListOf(atLeast(it)) } ?: mutableListOf(),
            )
        }

    private fun minimumCoverage(): Double? = System.getProperty(MINIMUM_COVERAGE_PROPERTY)?.toDouble()

    private fun atLeast(minimum: Double) = Condition<Double>({ it >= minimum }, "matches if the coverage ratio is at least $minimum")

    companion object {
        private const val MINIMUM_COVERAGE_PROPERTY = "org.cibseven.community.process_test_coverage.ASSERT_AT_LEAST"
        private val collectors = ConcurrentHashMap<Class<*>, DefaultCollector>()
        private val helpers = ConcurrentHashMap<Class<*>, ProcessEngineCoverageExtensionHelper>()

        /** The collector of [testClass], shared by the engines of all its scenarios. */
        fun collector(testClass: Class<*>): DefaultCollector =
            collectors.getOrPut(testClass) { DefaultCollector(ExecutionContextModelProvider()) }
    }
}
