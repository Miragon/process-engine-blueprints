package io.miragon.common.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import io.miragon.common.architecture.FixtureFindings.Finding;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Every Checkstyle check we configured fires (repository ADR-0005). Maven runs Checkstyle with the real configuration
 * over {@code config/checkstyle/fixtures}, whose {@code src/main} and {@code src/test} mirror a module so the path-based
 * suppressions apply. Each fixture marks the findings it expects (see {@link FixtureFindings}); Checkstyle must report
 * exactly those.
 */
class CheckstyleRulesFireTest {

    private static final Path FIXTURES = Path.of("../../config/checkstyle/fixtures");
    private static final Path REPORT = Path.of("target/guardrail-fixtures/checkstyle-result.xml");

    @Test
    void eachFixtureReportsExactlyWhatItsMarkersExpect() {
        Set<Finding> expected = FixtureFindings.expected(FIXTURES);

        assertThat(expected).isNotEmpty();
        assertThat(FixtureFindings.reported(REPORT, FIXTURES, "error", "line", "source", CheckstyleRulesFireTest::checkName))
                .containsExactlyInAnyOrderElementsOf(expected);
    }

    /** {@code com.puppycrawl.tools.checkstyle.checks.sizes.MethodLengthCheck#methodLength} becomes {@code MethodLength#methodLength}. */
    private static String checkName(String source) {
        return source.substring(source.lastIndexOf('.') + 1).replace("Check", "");
    }
}
