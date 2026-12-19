package io.miragon.common.architecture

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import org.w3c.dom.NodeList
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Every detekt rule we configured fires (repository ADR-0005). The Gradle task `detektGuardrailFixtures` runs detekt
 * with the real configuration over `config/detekt/fixtures`, whose `src/main` and `src/test` mirror a module so the
 * path-based settings apply. A fixture marks each finding it expects with `// expect: <rule>` on the line before;
 * detekt must report exactly those, and every other line must stay clean.
 *
 * LongParameterList is missing on purpose: detekt 2 runs it only with type resolution, which `check` does not use yet.
 */
class DetektRulesFireTest {

    @Test
    fun `each fixture reports exactly what its markers expect`() {
        val expected = expectedFindings()

        assertThat(expected).isNotEmpty()
        assertThat(reportedFindings()).containsExactlyInAnyOrderElementsOf(expected)
    }

    private data class Finding(
        val fixture: String,
        val line: Int,
        val rule: String,
    )

    private fun expectedFindings() =
        FIXTURES
            .walk()
            .filter { it.isFile }
            .flatMap { file ->
                file.readLines().withIndex().flatMap { (index, line) ->
                    MARKER.find(line)?.groupValues?.get(1)?.split(",").orEmpty().map { rule ->
                        Finding(file.relativeTo(FIXTURES).invariantSeparatorsPath, index + 2, rule.trim())
                    }
                }
            }.toSet()

    private fun reportedFindings() =
        DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder()
            .parse(REPORT)
            .getElementsByTagName("file")
            .elements()
            .flatMap { file ->
                file.getElementsByTagName("error").elements().map { error ->
                    Finding(
                        fixture = file.getAttribute("name").substringAfter(FIXTURES_PATH_IN_REPORT),
                        line = error.getAttribute("line").toInt(),
                        rule = error.getAttribute("source").removePrefix("detekt."),
                    )
                }
            }.toSet()

    private fun NodeList.elements() = (0 until length).map { item(it) as Element }

    private companion object {
        val FIXTURES = File("../../config/detekt/fixtures")
        val REPORT = File("build/reports/detekt/guardrailFixtures.xml")
        const val FIXTURES_PATH_IN_REPORT = "config/detekt/fixtures/"
        val MARKER = Regex("// expect: (.+)$")
    }
}
