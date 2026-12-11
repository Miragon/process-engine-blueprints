package io.miragon.blueprint.adapter.process.model;

import io.miragon.bpmn.domain.shared.ProcessEngine;
import io.miragon.bpmn.domain.validation.ValidationRule;
import io.miragon.bpmn.testing.BpmnRules;
import io.miragon.bpmn.testing.BpmnValidator;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Validates the BPMN models themselves (structure, not behaviour) with the {@code bpmn-to-code-testing}
 * rule engine: all built-in Zeebe rules ({@link BpmnRules#all}) and the opt-in
 * {@link BpmnRules#NO_SCRIPT}. Runs at build time from the classpath — no engine required.
 */
class BikeLeasingModelValidationTest {

    @Test
    @DisplayName("the bpmn models satisfy all rules")
    void theBpmnModelsSatisfyAllRules() {
        List<ValidationRule> rules = new ArrayList<>(BpmnRules.all());
        rules.add(BpmnRules.NO_SCRIPT);

        BpmnValidator
            .fromClasspath("bpmn/")
            .engine(ProcessEngine.ZEEBE)
            .withRules(rules)
            .validate()
            .assertNoViolations();
    }
}
