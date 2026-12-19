package io.miragon.common.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import io.miragon.common.architecture.FixtureFindings.Finding;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * Every PMD rule we configured fires (repository ADR-0005). Maven runs PMD with the real rule set and the build's
 * excludes over {@code config/pmd/fixtures}. Each fixture marks the findings it expects (see {@link FixtureFindings});
 * PMD must report exactly those, so the generated file of the process API stays clean and the hand-written code next to
 * it does not.
 */
class PmdRulesFireTest {

    private static final Path FIXTURES = Path.of("../../config/pmd/fixtures");
    private static final Path REPORT = Path.of("target/guardrail-fixtures/pmd/pmd.xml");

    @Test
    void eachFixtureReportsExactlyWhatItsMarkersExpect() {
        Set<Finding> expected = FixtureFindings.expected(FIXTURES);

        assertThat(expected).isNotEmpty();
        assertThat(FixtureFindings.reported(REPORT, FIXTURES, "violation", "beginline", "rule", UnaryOperator.identity()))
                .containsExactlyInAnyOrderElementsOf(expected);
    }
}
