package io.miragon.common.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Every Checkstyle check we configured fires (repository ADR-0005). Maven runs Checkstyle with the real configuration
 * over {@code config/checkstyle/fixtures}, whose {@code src/main} and {@code src/test} mirror a module so the
 * path-based suppressions apply. Each fixture must report exactly its checks; the ones whose Javadoc starts with
 * "Allowed:" prove an exception and must stay clean. A redundant {@code java.lang} import counts as unused too.
 */
class CheckstyleRulesFireTest {

    private static final Path FIXTURES = Path.of("../../config/checkstyle/fixtures");
    private static final Path REPORT = Path.of("target/guardrail-fixtures/checkstyle-result.xml");

    private static final Map<String, Set<String>> EXPECTED_CHECKS_BY_FIXTURE = Map.ofEntries(
            Map.entry("src/main/OneTopLevelClass.java", Set.of("OneTopLevelClass")),
            Map.entry("src/main/AvoidStarImport.java", Set.of("AvoidStarImport")),
            Map.entry("src/main/AvoidStarImportOfJavaUtil.java", Set.of()),
            Map.entry("src/main/RedundantImport.java", Set.of("RedundantImport", "UnusedImports")),
            Map.entry("src/main/UnusedImports.java", Set.of("UnusedImports")),
            Map.entry("src/main/EmptyBlock.java", Set.of("EmptyBlock")),
            Map.entry("src/main/EmptyCatchBlock.java", Set.of("EmptyCatchBlock")),
            Map.entry("src/main/EmptyStatement.java", Set.of("EmptyStatement")),
            Map.entry("src/main/NeedBraces.java", Set.of("NeedBraces")),
            Map.entry("src/main/EqualsHashCode.java", Set.of("EqualsHashCode")),
            Map.entry("src/main/MissingSwitchDefault.java", Set.of("MissingSwitchDefault")),
            Map.entry("src/main/SimplifyBooleanExpression.java", Set.of("SimplifyBooleanExpression")),
            Map.entry("src/main/SimplifyBooleanReturn.java", Set.of("SimplifyBooleanReturn")),
            Map.entry("src/main/FinalClass.java", Set.of("FinalClass")),
            Map.entry("src/main/HideUtilityClassConstructor.java", Set.of("HideUtilityClassConstructor")),
            Map.entry("src/main/HideUtilityClassConstructorOfAConfiguration.java", Set.of()),
            Map.entry("src/main/ModifierOrder.java", Set.of("ModifierOrder")),
            Map.entry("src/main/RedundantModifier.java", Set.of("RedundantModifier")),
            Map.entry("src/main/UnnecessaryParentheses.java", Set.of("UnnecessaryParentheses")),
            Map.entry("src/main/MultipleVariableDeclarations.java", Set.of("MultipleVariableDeclarations")),
            Map.entry("src/main/OneStatementPerLine.java", Set.of("OneStatementPerLine")),
            Map.entry("src/main/CyclomaticComplexity.java", Set.of("CyclomaticComplexity")),
            Map.entry("src/main/NPathComplexity.java", Set.of("NPathComplexity")),
            Map.entry("src/main/MethodLength.java", Set.of("MethodLength#methodLength")),
            Map.entry("src/test/MethodLengthInATest.java", Set.of()),
            Map.entry("src/test/MethodLengthOfATest.java", Set.of("MethodLength#testMethodLength")),
            Map.entry("src/main/NestedIfDepth.java", Set.of("NestedIfDepth")),
            Map.entry("src/main/NestedForDepth.java", Set.of("NestedForDepth")),
            Map.entry("src/main/NestedTryDepth.java", Set.of("NestedTryDepth")),
            Map.entry("src/main/ParameterNumber.java", Set.of("ParameterNumber")),
            Map.entry("src/main/BikeEntity.java", Set.of()),
            Map.entry("src/main/MagicNumber.java", Set.of("MagicNumber")),
            Map.entry("src/test/MagicNumberInATest.java", Set.of()),
            Map.entry("src/main/ReturnCount.java", Set.of("ReturnCount")),
            Map.entry("src/main/NewlineAtEndOfFile.java", Set.of("NewlineAtEndOfFile")),
            Map.entry("src/main/adapter/process/FixtureProcessApi.java", Set.of()));

    @Test
    void eachFixtureReportsExactlyItsChecks() {
        Map<String, Set<String>> reported = ReportedFindings.read(REPORT, FIXTURES, "error", "source",
                CheckstyleRulesFireTest::checkName);

        assertThat(reported).isEqualTo(EXPECTED_CHECKS_BY_FIXTURE);
    }

    /** {@code com.puppycrawl.tools.checkstyle.checks.sizes.MethodLengthCheck#methodLength} becomes {@code MethodLength#methodLength}. */
    private static String checkName(String source) {
        return source.substring(source.lastIndexOf('.') + 1).replace("Check", "");
    }
}
