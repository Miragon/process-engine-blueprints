package io.miragon.blueprint.adapter.process.model

import io.miragon.bpmn.domain.shared.ProcessEngine
import io.miragon.bpmn.testing.BpmnValidator
import org.junit.jupiter.api.Test

/**
 * [ServiceTaskExternalTopicRule] fires (repository ADR-0005). The fixture model holds one service task per kind of
 * implementation: a delegate expression, a `camunda:class` and a `${...}` expression break the rule, an external task
 * keeps it, and a task without an implementation is left to the built-in rule. It lives in the test resources, outside
 * the bpmn/ folder the engine deploys from.
 */
class ServiceTaskExternalTopicRuleTest {

    private val rule = ServiceTaskExternalTopicRule()

    @Test
    fun `the rule reports every service task that is no external task`() {
        BpmnValidator
            .fromClasspath("io/miragon/blueprint/adapter/process/model/")
            .engine(ProcessEngine.CAMUNDA_7)
            .withRules(rule)
            .validate()
            .assertViolationCount(3)
            .assertViolation(rule.id, "serviceTask_delegateExpression")
            .assertViolation(rule.id, "serviceTask_javaClass")
            .assertViolation(rule.id, "serviceTask_expression")
    }
}
