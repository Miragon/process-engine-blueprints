package io.miragon.blueprint

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import io.miragon.common.architecture.EngineBoundaryArchitectureTest
import io.miragon.common.architecture.ServiceArchitectureTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/**
 * Runs the reusable ArchUnit + Konsist suite against this service's base package.
 * The rules live in the `:service:common-architecture-tests` module.
 *
 * The job workers are transactional too: process-engine-worker writes its idempotency registry in the transaction
 * it opens around a worker (ADR-0017).
 */
class ArchitectureTest : ServiceArchitectureTest(
    rootPackage = "io.miragon.blueprint",
    transactionalPackages = listOf("..application.service..", "..adapter.inbound.zeebe.."),
) {

    /** Engine types stay in the engine adapters; the rest of the service reaches the engine through ports. */
    @Nested
    inner class EngineBoundary : EngineBoundaryArchitectureTest(
        rootPackage = "io.miragon.blueprint",
        enginePackages = listOf("dev.bpmcrafters.."), // io.camunda.. is banned everywhere, see the rule below
        engineAdapterPackages = listOf(
            "..adapter.inbound.zeebe..",
            "..adapter.outbound.zeebe..",
            "..adapter.process..",
        ),
    )

    /** What this blueprint shows: the service reaches the engine through the process-engine-api alone. */
    @Test
    fun `the service does not use the Camunda client directly`() {
        val productionClasses = ClassFileImporter()
            .withImportOption(DoNotIncludeTests())
            .importPackages("io.miragon.blueprint")

        noClasses().should().dependOnClassesThat().resideInAPackage("io.camunda..").check(productionClasses)
    }
}
