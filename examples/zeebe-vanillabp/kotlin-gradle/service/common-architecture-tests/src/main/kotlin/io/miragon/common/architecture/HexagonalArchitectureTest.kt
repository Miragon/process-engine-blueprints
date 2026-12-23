package io.miragon.common.architecture

import com.tngtech.archunit.core.domain.JavaClass.Predicates.INTERFACES
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage
import com.tngtech.archunit.core.domain.properties.HasName.Predicates.name
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition
import com.tngtech.archunit.library.Architectures
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition
import io.miragon.common.architecture.condition.InterfaceImplementationConditions
import io.miragon.common.architecture.condition.UseCaseDependencyConditions.onlyFulfilOneUseCase
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

/**
 * ArchUnit half of the combined suite: the *dependency & structure* rules, checked against the
 * resolved bytecode graph. Naming conventions live in [NamingConventionArchitectureTest].
 *
 * The `adapter.process` package holds the **generated** BPMN process API and the VanillaBP workflow
 * aggregate with its repository, which the inbound workflow tasks, the outbound workflow adapter and the
 * outbound persistence all work on. It is a
 * technical seam that does not fit the inbound/outbound split, so it is excluded from the
 * adapter-location rule and ignored by the layered-architecture completeness check. It is also the one
 * place besides the workflow adapters which may use the VanillaBP SPI: the aggregate declares what the BPMS
 * gets to see with `@SyncWithBPMS` and `@NoSyncWithBPMS`.
 *
 * [productionCode] decides which classes count as production code. The guardrail proofs widen it to their
 * fixtures, which compile with the tests.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class HexagonalArchitectureTest(
    val rootPackage: String,
    productionCode: ImportOption = DoNotIncludeTests(),
) {

    private var allClasses =
        ClassFileImporter()
            .importPackages(rootPackage)

    private val productionClasses =
        ClassFileImporter()
            .withImportOption(productionCode)
            .importPackages(rootPackage)

    /** The domain, the application layer itself, the language and Spring's `@Service` and `@Transactional`. */
    private val mayBeUsedByTheApplicationLayer =
        resideInAnyPackage("$rootPackage.domain..", "$rootPackage.application..", *APPLICATION_ALLOWED_PACKAGES)
            .or(SPRING_TYPES_A_SERVICE_MAY_USE)

    @Test
    fun `hexagonal architecture should be respected`() {
        val architectureRule =
            Architectures
                .layeredArchitecture()
                .consideringOnlyDependenciesInLayers()
                .layer("Domain")
                .definedBy("..domain..")
                .layer("In-Ports")
                .definedBy("..application.port.inbound..")
                .layer("Out-Ports")
                .definedBy("..application.port.outbound..")
                .layer("In-Adapters")
                .definedBy("..adapter.inbound..")
                .layer("Out-Adapters")
                .definedBy("..adapter.outbound..")
                .layer("Application")
                .definedBy("..application.service..")
                .whereLayer("In-Ports")
                .mayOnlyBeAccessedByLayers("Application", "In-Adapters")
                .whereLayer("Out-Ports")
                .mayOnlyBeAccessedByLayers("Application", "Out-Adapters")
                .whereLayer("In-Adapters")
                .mayNotBeAccessedByAnyLayer()
                .whereLayer("Out-Adapters")
                .mayNotBeAccessedByAnyLayer()
                .whereLayer("Application")
                .mayNotBeAccessedByAnyLayer()
                .whereLayer("Domain")
                .mayNotAccessAnyLayer()
                .ensureAllClassesAreContainedInArchitectureIgnoring(
                    rootPackage,
                    "$rootPackage.architecture",
                    "$rootPackage.adapter.process..",
                )

        // Production code only: test classes (process tests, fixtures) live outside the layers.
        architectureRule.because("dependencies point inward: reach another layer only through its port, and keep the domain free of every other layer").check(productionClasses)
    }

    @Nested
    inner class DomainTests {

        @Test
        fun `domain layer is technology neutral`() {
            ArchRuleDefinition
                .classes()
                .that()
                .resideInAPackage("..domain..")
                .should()
                .onlyDependOnClassesThat()
                .resideInAnyPackage("$rootPackage.domain..", *DOMAIN_ALLOWED_PACKAGES)
                .because("the domain stays free of frameworks: keep framework and infrastructure types in an adapter and map them to domain types there")
                .check(productionClasses)
        }
    }

    @Nested
    inner class GeneralPortTests {

        @Test
        fun `application ports should be interfaces`() {
            ArchRuleDefinition
                .classes()
                .that()
                .resideInAPackage("..application.port.inbound..")
                .or()
                .resideInAPackage("..application.port.outbound..")
                .and()
                .areTopLevelClasses()
                .should()
                .beInterfaces()
                .because("ports are interfaces: implement an inbound port in a service and an outbound port in an adapter")
                .check(allClasses)
        }

        @Test
        fun `ports should not depend on services`() {
            ArchRuleDefinition
                .noClasses()
                .that()
                .resideInAPackage("..application.port..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("..application.service..")
                .because("ports decouple adapters from services: use domain types or the port's own types in its signature, never a service")
                .check(allClasses)
        }
    }

    @Nested
    inner class ApplicationTests {

        @Test
        fun `application layer only orchestrates`() {
            ArchRuleDefinition
                .classes()
                .that()
                .resideInAPackage("..application..")
                .should()
                .onlyDependOnClassesThat(mayBeUsedByTheApplicationLayer)
                .because(
                    "the application layer only orchestrates and takes nothing from Spring but @Service and @Transactional: " +
                        "move infrastructure code into an adapter behind an outbound port",
                ).check(productionClasses)
        }

        @Test
        fun `application classes reside in service or port sub-packages`() {
            ArchRuleDefinition
                .classes()
                .that()
                .resideInAPackage("..application..")
                .should()
                .resideInAnyPackage("..application.service..", "..application.port..")
                .because("the application layer holds services and ports: move the class to application.service or application.port, or into the domain")
                .check(allClasses)
        }

        @Test
        fun `application service should implement exactly one use-case`() {
            ArchRuleDefinition
                .classes()
                .that()
                .resideInAPackage("..application.service..")
                .should(InterfaceImplementationConditions.implementExactlyOneInterfaceFrom("application.port.inbound"))
                .because("an application service implements exactly one inbound port: split a service that implements several, or add the UseCase or Query it implements")
                .check(productionClasses)
        }

        @Test
        fun `application service should not depends on other application services`() {
            ArchRuleDefinition
                .noClasses()
                .that()
                .resideInAPackage("..application.service..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("..application.service..")
                .because("services do not depend on each other: move shared logic into the domain or behind an outbound port")
                .check(productionClasses)
        }

        @Test
        fun `application service should not use any inbound port`() {
            ArchRuleDefinition
                .noClasses()
                .that()
                .resideInAPackage("..application.service..")
                .should()
                .accessClassesThat(
                    resideInAPackage("..application.port.inbound..").and(INTERFACES),
                ).because("a service implements its own use case but never calls another: move shared logic into the domain or behind an outbound port")
                .check(productionClasses)
        }
    }

    @Nested
    inner class AdapterTests {

        @Test
        fun `adapter classes reside in inbound or outbound sub-packages`() {
            ArchRuleDefinition
                .classes()
                .that()
                .resideInAPackage("..adapter..")
                .and()
                .resideOutsideOfPackage("..adapter.process..")
                .should()
                .resideInAnyPackage("..adapter.inbound..", "..adapter.outbound..")
                .because("adapters are inbound (driving) or outbound (driven): move the class to adapter.inbound.<technology> or adapter.outbound.<technology>")
                .check(allClasses)
        }

        @Test
        fun `process adapter holds only the generated process API and the engine configuration`() {
            ArchRuleDefinition
                .classes()
                .that()
                .resideInAPackage("$rootPackage.adapter.process..")
                .and()
                .areTopLevelClasses()
                .should()
                .beAnnotatedWith(GENERATED_BY_BPMN_TO_CODE)
                .orShould()
                .haveSimpleNameEndingWith("Configuration")
                .orShould()
                .haveSimpleNameEndingWith("Aggregate")
                .orShould()
                .haveSimpleNameEndingWith("Repository")
                .because(
                    "adapter.process holds only what bpmn-to-code generates, the engine's configuration and the workflow aggregate with its repository: " +
                        "change the BPMN model and regenerate, and move hand-written code into adapter.inbound or adapter.outbound",
                ).check(productionClasses)
        }

        @Test
        fun `out adapters should not reference in ports`() {
            ArchRuleDefinition
                .noClasses()
                .that()
                .resideInAPackage("..adapter.outbound..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("..application.port.inbound..")
                .because("outbound adapters are driven and never call a use case: return the result to the calling service instead")
                .check(allClasses)
        }

        @Test
        fun `adapters do not depend on each other`() {
            SlicesRuleDefinition
                .slices()
                .matching("$rootPackage.adapter.(*).(*)..")
                .namingSlices("adapter.$1.$2")
                .should()
                .notDependOnEachOther()
                .because(
                    "adapters do not depend on each other: an adapter uses only application ports, the domain and adapter.process; " +
                        "translate a technology type, exceptions included, in the adapter that owns it",
                ).check(productionClasses)
        }

        @Test
        fun `in adapters should not implement out ports`() {
            ArchRuleDefinition
                .noClasses()
                .that()
                .resideInAPackage("..adapter.inbound..")
                .should()
                .implement(resideInAPackage("..application.port.outbound.."))
                .because("inbound adapters drive use cases and implement no outbound port: implement the port in an adapter.outbound package")
                .check(allClasses)
        }

        @Test
        fun `in adapters should only offer one use-case or query`() {
            ArchRuleDefinition
                .classes()
                .that()
                .resideInAPackage("..adapter.inbound..")
                .should(onlyFulfilOneUseCase)
                .because("an inbound adapter calls exactly one use case or query: split it into one adapter per inbound port")
                .check(productionClasses)
        }
    }

    @Nested
    inner class ProcessEngineTests {

        @Test
        fun `process engine is only reached through VanillaBP`() {
            ArchRuleDefinition
                .noClasses()
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(*PROCESS_ENGINE_PACKAGES)
                .because("VanillaBP is the only gateway to the process engine: reach the engine through the VanillaBP API in the workflow adapters")
                .check(productionClasses)
        }

        @Test
        fun `VanillaBP is only bound in the workflow adapters`() {
            ArchRuleDefinition
                .noClasses()
                .that()
                .resideOutsideOfPackages(
                    "..adapter.inbound.workflow..",
                    "..adapter.outbound.workflow..",
                    "..adapter.process..",
                ).should()
                .dependOnClassesThat()
                .resideInAPackage("io.vanillabp..")
                .because(
                    "Workflow tasks and the process service are bound in the workflow adapters; the workflow aggregate " +
                        "in adapter.process only declares what the BPMS gets to see",
                )
                .check(productionClasses)
        }
    }

    private companion object {

        /** bpmn-to-code annotates every top-level type it generates with it: each process API and each shared definition. */
        const val GENERATED_BY_BPMN_TO_CODE = "io.miragon.bpmn.runtime.GeneratedByBpmnToCode"

        /** Engine and engine-abstraction APIs the service must not touch directly. */
        val PROCESS_ENGINE_PACKAGES =
            arrayOf(
                "io.camunda..",
                "org.camunda..",
                "org.cibseven..",
                "org.operaton..",
                "dev.bpmcrafters..",
                // the adapter, and the platform integration which VanillaBP 2 keeps in io.vanillabp.integration
                "io.vanillabp.camunda8..",
                "io.vanillabp.integration..",
            )

        /**
         * Packages the domain may depend on besides its own — pure language & serialization, no infrastructure.
         * The service's own layers are anchored at the root package in the rules, so that a library's `domain`
         * package (`org.springframework.data.domain`) does not count as the domain.
         */
        val DOMAIN_ALLOWED_PACKAGES =
            arrayOf(
                "java..",
                "kotlin..",
                "kotlinx..",
                "org.jetbrains..",
                "", // allows the usage of primitive types
            )

        /** Packages the application layer may depend on besides the domain and its own — the language; Spring only for `@Service` and `@Transactional`. */
        val APPLICATION_ALLOWED_PACKAGES =
            arrayOf(
                "java..",
                "kotlin..",
                "org.jetbrains..",
                "", // allows the usage of primitive types
            )

        /**
         * The only Spring types a service may use: `@Service` and `@Transactional`, together with `Propagation`
         * and `Isolation`, the enums `@Transactional`'s attributes are typed with.
         */
        val SPRING_TYPES_A_SERVICE_MAY_USE =
            name("org.springframework.stereotype.Service")
                .or(name("org.springframework.transaction.annotation.Transactional"))
                .or(name("org.springframework.transaction.annotation.Propagation"))
                .or(name("org.springframework.transaction.annotation.Isolation"))
    }
}
