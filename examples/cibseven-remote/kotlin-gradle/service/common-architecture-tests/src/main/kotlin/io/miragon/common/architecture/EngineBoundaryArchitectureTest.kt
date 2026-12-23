package io.miragon.common.architecture

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

/**
 * Keeps the process engine behind its adapters: engine types may appear only in the packages a service
 * names as its engine adapters. The rest of the service reaches the engine through ports, so swapping the
 * engine touches the adapters alone.
 *
 * A service wires it in as a nested class of its `ArchitectureTest`, naming its engine's packages and the
 * packages allowed to use them:
 *
 * ```kotlin
 * @Nested
 * inner class EngineBoundary : EngineBoundaryArchitectureTest(
 *     rootPackage = "io.miragon.blueprint",
 *     enginePackages = listOf("org.cibseven.."),
 *     engineAdapterPackages = listOf("..adapter.inbound.cibseven..", "..adapter.outbound.cibseven.."),
 * )
 * ```
 *
 * [productionCode] decides which classes count as production code. The guardrail proofs widen it to their
 * fixtures, which compile with the tests.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class EngineBoundaryArchitectureTest(
    rootPackage: String,
    private val enginePackages: List<String>,
    private val engineAdapterPackages: List<String>,
    productionCode: ImportOption = DoNotIncludeTests(),
) {

    private val productionClasses =
        ClassFileImporter()
            .withImportOption(productionCode)
            .importPackages(rootPackage)

    @Test
    fun `engine types stay in the engine adapters`() {
        noClasses()
            .that()
            .resideOutsideOfPackages(*engineAdapterPackages.toTypedArray())
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(*enginePackages.toTypedArray())
            .because(
                "engine types stay in the engine adapters: translate engine types and exceptions there, " +
                    "for example into NoSuchElementException or a domain type, and offer the rest of the " +
                    "service only ports",
            ).check(productionClasses)
    }
}
