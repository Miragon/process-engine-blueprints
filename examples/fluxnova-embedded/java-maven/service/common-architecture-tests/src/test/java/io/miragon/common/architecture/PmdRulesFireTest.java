package io.miragon.common.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * Every PMD rule we configured fires (repository ADR-0005). Maven runs PMD with the real rule set and the build's
 * excludes over {@code config/pmd/fixtures}. Each fixture must report exactly its rules; the generated files of the
 * process API are excluded and must stay clean, the hand-written code next to them must not.
 */
class PmdRulesFireTest {

    private static final Path FIXTURES = Path.of("../../config/pmd/fixtures");
    private static final Path REPORT = Path.of("target/guardrail-fixtures/pmd/pmd.xml");

    private static final Map<String, Set<String>> EXPECTED_RULES_BY_FIXTURE = Map.ofEntries(
            Map.entry("src/main/CognitiveComplexity.java", Set.of("CognitiveComplexity")),
            Map.entry("src/main/adapter/process/EngineConfiguration.java", Set.of("CognitiveComplexity")),
            Map.entry("src/main/adapter/process/FixtureProcessApi.java", Set.of()),
            Map.entry("src/main/adapter/process/ServiceTasks.java", Set.of()),
            Map.entry("src/main/adapter/process/Messages.java", Set.of()),
            Map.entry("src/main/adapter/process/Signals.java", Set.of()),
            Map.entry("src/main/adapter/process/ProcessVariables.java", Set.of()),
            Map.entry("src/main/adapter/process/Errors.java", Set.of()),
            Map.entry("src/main/adapter/process/Escalations.java", Set.of()));

    @Test
    void eachFixtureReportsExactlyItsRules() {
        Map<String, Set<String>> reported = ReportedFindings.read(REPORT, FIXTURES, "violation", "rule", UnaryOperator.identity());

        assertThat(reported).isEqualTo(EXPECTED_RULES_BY_FIXTURE);
    }
}
