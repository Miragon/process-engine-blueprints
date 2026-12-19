package io.miragon.blueprint.adapter.process.model;

import io.miragon.bpmn.domain.shared.ProcessEngine;
import io.miragon.bpmn.testing.BpmnValidator;
import org.junit.jupiter.api.Test;

/**
 * {@link ServiceTaskDelegateExpressionRule} fires (repository ADR-0005). The fixture model holds one service task per
 * kind of implementation: a {@code camunda:class}, a {@code ${...}} expression and an external task break the rule, a
 * delegate expression keeps it, and a task without an implementation is left to the built-in rule. It lives in the
 * test resources, outside the bpmn/ folder the engine deploys from.
 */
class ServiceTaskDelegateExpressionRuleTest {

    private final ServiceTaskDelegateExpressionRule rule = new ServiceTaskDelegateExpressionRule();

    @Test
    void theRuleReportsEveryServiceTaskThatDoesNotUseADelegateExpression() {
        BpmnValidator
                .fromClasspath("io/miragon/blueprint/adapter/process/model/")
                .engine(ProcessEngine.CAMUNDA_7)
                .withRules(rule)
                .validate()
                .assertViolationCount(3)
                .assertViolation(rule.getId(), "serviceTask_javaClass", null)
                .assertViolation(rule.getId(), "serviceTask_expression", null)
                .assertViolation(rule.getId(), "serviceTask_externalTopic", null);
    }
}
