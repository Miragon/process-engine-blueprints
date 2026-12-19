package io.miragon.common.architecture

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Every detekt rule we configured fires (repository ADR-0005). The Gradle task `detektGuardrailFixtures` runs detekt
 * with the real configuration over `config/detekt/fixtures`, whose `src/main` and `src/test` mirror a module so the
 * path-based settings apply. Each fixture must report exactly its rules; the ones that start with "Allowed:" prove an
 * exception and must stay clean.
 *
 * LongParameterList is missing on purpose: detekt 2 runs it only with type resolution, which `check` does not use yet.
 */
class DetektRulesFireTest {

    @Test
    fun `each fixture reports exactly its rules`() {
        val reportedRules = reportedRulesByFixture()
        val rulesByFixture = fixtures().associateWith { reportedRules[it].orEmpty() }

        assertThat(rulesByFixture).isEqualTo(EXPECTED_RULES_BY_FIXTURE)
    }

    private fun fixtures() =
        FIXTURES
            .walk()
            .filter { it.isFile }
            .map { it.relativeTo(FIXTURES).invariantSeparatorsPath }
            .toSet()

    private fun reportedRulesByFixture(): Map<String, Set<String>> {
        val report = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(REPORT)
        val files = report.getElementsByTagName("file")
        return (0 until files.length)
            .map { files.item(it) as Element }
            .associate { file ->
                val errors = file.getElementsByTagName("error")
                val rules = (0 until errors.length).map { (errors.item(it) as Element).getAttribute("source").removePrefix("detekt.") }
                file.getAttribute("name").substringAfter(FIXTURES_PATH_IN_REPORT) to rules.toSet()
            }
    }

    private companion object {
        val FIXTURES = File("../../config/detekt/fixtures")
        val REPORT = File("build/reports/detekt/guardrailFixtures.xml")
        const val FIXTURES_PATH_IN_REPORT = "config/detekt/fixtures/"

        val EXPECTED_RULES_BY_FIXTURE =
            mapOf(
                "src/main/FunctionNaming.kt" to setOf("FunctionNaming"),
                "src/main/FunctionNamingOfATest.kt" to emptySet(),
                "src/main/CognitiveComplexMethod.kt" to setOf("CognitiveComplexMethod"),
                "src/main/CyclomaticComplexMethod.kt" to setOf("CyclomaticComplexMethod"),
                "src/main/LongMethod.kt" to setOf("LongMethod"),
                "src/test/LongMethodInATest.kt" to emptySet(),
                "src/test/LongMethodOfATest.kt" to setOf("LongMethod/tests"),
                "src/main/NestedBlockDepth.kt" to setOf("NestedBlockDepth"),
                "src/main/TooManyFunctionsOverridden.kt" to emptySet(),
                "src/main/adapter/process/FixtureProcessApi.kt" to emptySet(),
                "src/main/adapter/process/ServiceTasks.kt" to emptySet(),
                "src/main/adapter/process/Messages.kt" to emptySet(),
                "src/main/adapter/process/Signals.kt" to emptySet(),
                "src/main/adapter/process/ProcessVariables.kt" to emptySet(),
                "src/main/adapter/process/Errors.kt" to emptySet(),
                "src/main/adapter/process/Escalations.kt" to emptySet(),
                "src/main/adapter/process/EngineConfiguration.kt" to setOf("FunctionNaming"),
            )
    }
}
