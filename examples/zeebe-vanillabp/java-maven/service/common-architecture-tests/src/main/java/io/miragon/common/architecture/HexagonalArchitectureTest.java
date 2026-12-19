package io.miragon.common.architecture;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.INTERFACES;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.properties.HasName;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import com.tngtech.archunit.library.Architectures;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;
import io.miragon.common.architecture.condition.InterfaceImplementationConditions;
import io.miragon.common.architecture.condition.UseCaseDependencyConditions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

/**
 * ArchUnit half of the suite: the <em>dependency &amp; structure</em> rules, checked against the
 * resolved bytecode graph. Naming conventions live in {@link NamingConventionArchitectureTest}.
 *
 * <p>The {@code adapter.process} package holds the <strong>generated</strong> BPMN process API and the
 * VanillaBP workflow aggregate with its repository, which the inbound workflow tasks, the outbound workflow
 * adapter and the outbound persistence all work on. It is a technical seam that does not fit the inbound/outbound split, so it is excluded from
 * the adapter-location rule and ignored by the layered-architecture completeness check. It is also the one
 * place besides the workflow adapters which may use the VanillaBP SPI: the aggregate declares what the BPMS
 * gets to see with {@code @SyncWithBPMS} and {@code @NoSyncWithBPMS}.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class HexagonalArchitectureTest {

    /** Engine and engine-abstraction APIs the service must not touch directly. */
    private static final String[] PROCESS_ENGINE_PACKAGES = {
            "io.camunda..",
            "org.camunda..",
            "org.cibseven..",
            "org.operaton..",
            "dev.bpmcrafters..",
            // the adapter, and the platform integration which VanillaBP 2 keeps in io.vanillabp.integration
            "io.vanillabp.camunda8..",
            "io.vanillabp.integration..",
    };

    /**
     * Packages the domain may depend on besides its own — pure language, no infrastructure. The service's own
     * layers are anchored at the root package in the rules, so that a library's {@code domain} package
     * ({@code org.springframework.data.domain}) does not count as the domain.
     */
    private static final String[] DOMAIN_ALLOWED_PACKAGES = {
            "java..",
            "", // allows the usage of primitive types
    };

    /** Packages the application layer may depend on besides the domain and its own — the language; Spring only for {@code @Service} and {@code @Transactional}. */
    private static final String[] APPLICATION_ALLOWED_PACKAGES = {
            "java..",
            "", // allows the usage of primitive types
    };

    /**
     * The only Spring types a service may use: {@code @Service} and {@code @Transactional}, together with
     * {@code Propagation} and {@code Isolation}, the enums {@code @Transactional}'s attributes are typed with.
     */
    private static final DescribedPredicate<HasName> SPRING_TYPES_A_SERVICE_MAY_USE =
            name("org.springframework.stereotype.Service")
                    .or(name("org.springframework.transaction.annotation.Transactional"))
                    .or(name("org.springframework.transaction.annotation.Propagation"))
                    .or(name("org.springframework.transaction.annotation.Isolation"));

    /** bpmn-to-code annotates every top-level type it generates with it: each process API and each shared definition. */
    private static final String GENERATED_BY_BPMN_TO_CODE = "io.miragon.bpmn.runtime.GeneratedByBpmnToCode";

    protected abstract String rootPackage();

    /**
     * Which classes count as production code. The guardrail proofs widen it to their fixtures, which compile with the
     * tests.
     */
    protected ImportOption productionCode() {
        return new ImportOption.DoNotIncludeTests();
    }

    private JavaClasses allClasses;
    private JavaClasses productionClasses;

    private JavaClasses allClasses() {
        if (allClasses == null) {
            allClasses = new ClassFileImporter().importPackages(rootPackage());
        }
        return allClasses;
    }

    /** The domain, the application layer itself, the language and Spring's {@code @Service} and {@code @Transactional}. */
    private DescribedPredicate<JavaClass> mayBeUsedByTheApplicationLayer() {
        return resideInAnyPackage(rootPackage() + ".domain..", rootPackage() + ".application..")
                .or(resideInAnyPackage(APPLICATION_ALLOWED_PACKAGES))
                .or(SPRING_TYPES_A_SERVICE_MAY_USE);
    }

    private JavaClasses productionClasses() {
        if (productionClasses == null) {
            productionClasses = new ClassFileImporter()
                    .withImportOption(productionCode())
                    .importPackages(rootPackage());
        }
        return productionClasses;
    }

    @Test
    void hexagonalArchitectureShouldBeRespected() {
        Architectures.LayeredArchitecture architectureRule =
                Architectures.layeredArchitecture()
                        .consideringOnlyDependenciesInLayers()
                        .layer("Domain").definedBy("..domain..")
                        .layer("In-Ports").definedBy("..application.port.inbound..")
                        .layer("Out-Ports").definedBy("..application.port.outbound..")
                        .layer("In-Adapters").definedBy("..adapter.inbound..")
                        .layer("Out-Adapters").definedBy("..adapter.outbound..")
                        .layer("Application").definedBy("..application.service..")
                        .whereLayer("In-Ports").mayOnlyBeAccessedByLayers("Application", "In-Adapters")
                        .whereLayer("Out-Ports").mayOnlyBeAccessedByLayers("Application", "Out-Adapters")
                        .whereLayer("In-Adapters").mayNotBeAccessedByAnyLayer()
                        .whereLayer("Out-Adapters").mayNotBeAccessedByAnyLayer()
                        .whereLayer("Application").mayNotBeAccessedByAnyLayer()
                        .whereLayer("Domain").mayNotAccessAnyLayer()
                        .ensureAllClassesAreContainedInArchitectureIgnoring(
                                rootPackage(),
                                rootPackage() + ".architecture",
                                rootPackage() + ".adapter.process..");

        // Production code only: test classes (process tests, fixtures) live outside the layers.
        architectureRule.because("dependencies point inward: reach another layer only through its port, and keep the domain free of every other layer").check(productionClasses());
    }

    @Test
    void domainLayerIsTechnologyNeutral() {
        ArchRuleDefinition.classes()
                .that().resideInAPackage("..domain..")
                .should().onlyDependOnClassesThat(resideInAnyPackage(rootPackage() + ".domain..")
                        .or(resideInAnyPackage(DOMAIN_ALLOWED_PACKAGES)))
                .because("the domain stays free of frameworks: keep framework and infrastructure types in an adapter and map them to domain types there")
                .check(productionClasses());
    }

    @Test
    void applicationPortsShouldBeInterfaces() {
        ArchRuleDefinition.classes()
                .that().resideInAPackage("..application.port.inbound..")
                .or().resideInAPackage("..application.port.outbound..")
                .and().areTopLevelClasses()
                .should().beInterfaces()
                .because("ports are interfaces: implement an inbound port in a service and an outbound port in an adapter")
                .check(allClasses());
    }

    @Test
    void portsShouldNotDependOnServices() {
        ArchRuleDefinition.noClasses()
                .that().resideInAPackage("..application.port..")
                .should().dependOnClassesThat().resideInAPackage("..application.service..")
                .because("ports decouple adapters from services: use domain types or the port's own types in its signature, never a service")
                .check(allClasses());
    }

    @Test
    void applicationLayerOnlyOrchestrates() {
        ArchRuleDefinition.classes()
                .that().resideInAPackage("..application..")
                .should().onlyDependOnClassesThat(mayBeUsedByTheApplicationLayer())
                .because("the application layer only orchestrates and takes nothing from Spring but @Service and @Transactional: "
                        + "move infrastructure code into an adapter behind an outbound port")
                .check(productionClasses());
    }

    @Test
    void applicationClassesResideInServiceOrPortSubPackages() {
        ArchRuleDefinition.classes()
                .that().resideInAPackage("..application..")
                .should().resideInAnyPackage("..application.service..", "..application.port..")
                .because("the application layer holds services and ports: move the class to application.service or application.port, or into the domain")
                .check(allClasses());
    }

    @Test
    void applicationServiceShouldImplementExactlyOneUseCase() {
        ArchRuleDefinition.classes()
                .that().resideInAPackage("..application.service..")
                .should(InterfaceImplementationConditions.implementExactlyOneInterfaceFrom("application.port.inbound"))
                .because("an application service implements exactly one inbound port: split a service that implements several, or add the UseCase or Query it implements")
                .check(productionClasses());
    }

    @Test
    void applicationServiceShouldNotDependOnOtherApplicationServices() {
        ArchRuleDefinition.noClasses()
                .that().resideInAPackage("..application.service..")
                .should().dependOnClassesThat().resideInAPackage("..application.service..")
                .because("services do not depend on each other: move shared logic into the domain or behind an outbound port")
                .check(productionClasses());
    }

    @Test
    void applicationServiceShouldNotUseAnyInboundPort() {
        ArchRuleDefinition.noClasses()
                .that().resideInAPackage("..application.service..")
                .should().accessClassesThat(resideInAPackage("..application.port.inbound..").and(INTERFACES))
                .because("a service implements its own use case but never calls another: move shared logic into the domain or behind an outbound port")
                .check(productionClasses());
    }

    @Test
    void adapterClassesResideInInboundOrOutboundSubPackages() {
        ArchRuleDefinition.classes()
                .that().resideInAPackage("..adapter..")
                .and().resideOutsideOfPackage("..adapter.process..")
                .should().resideInAnyPackage("..adapter.inbound..", "..adapter.outbound..")
                .because("adapters are inbound (driving) or outbound (driven): move the class to adapter.inbound.<technology> or adapter.outbound.<technology>")
                .check(allClasses());
    }

    @Test
    void processAdapterHoldsOnlyTheGeneratedProcessApiAndTheEngineConfiguration() {
        ArchRuleDefinition.classes()
                .that().resideInAPackage(rootPackage() + ".adapter.process..")
                .and().areTopLevelClasses()
                .should().beAnnotatedWith(GENERATED_BY_BPMN_TO_CODE)
                .orShould().haveSimpleNameEndingWith("Configuration")
                .orShould().haveSimpleNameEndingWith("Aggregate")
                .orShould().haveSimpleNameEndingWith("Repository")
                .because("adapter.process holds only what bpmn-to-code generates, the engine's configuration and the workflow aggregate with its repository: "
                        + "change the BPMN model and regenerate, and move hand-written code into adapter.inbound or adapter.outbound")
                .check(productionClasses());
    }

    @Test
    void outAdaptersShouldNotReferenceInPorts() {
        ArchRuleDefinition.noClasses()
                .that().resideInAPackage("..adapter.outbound..")
                .should().dependOnClassesThat().resideInAPackage("..application.port.inbound..")
                .because("outbound adapters are driven and never call a use case: return the result to the calling service instead")
                .check(allClasses());
    }

    @Test
    void adaptersDoNotDependOnEachOther() {
        SlicesRuleDefinition.slices()
                .matching(rootPackage() + ".adapter.(*).(*)..")
                .namingSlices("adapter.$1.$2")
                .should().notDependOnEachOther()
                .because("adapters do not depend on each other: an adapter uses only application ports, the domain and adapter.process; "
                        + "translate a technology type, exceptions included, in the adapter that owns it")
                .check(productionClasses());
    }

    @Test
    void inAdaptersShouldNotImplementOutPorts() {
        ArchRuleDefinition.noClasses()
                .that().resideInAPackage("..adapter.inbound..")
                .should().implement(resideInAPackage("..application.port.outbound.."))
                .because("inbound adapters drive use cases and implement no outbound port: implement the port in an adapter.outbound package")
                .check(allClasses());
    }

    @Test
    void inAdaptersShouldOnlyOfferOneUseCaseOrQuery() {
        ArchRuleDefinition.classes()
                .that().resideInAPackage("..adapter.inbound..")
                .should(UseCaseDependencyConditions.ONLY_FULFIL_ONE_USE_CASE)
                .because("an inbound adapter calls exactly one use case or query: split it into one adapter per inbound port")
                .check(productionClasses());
    }

    @Test
    void processEngineIsOnlyReachedThroughVanillaBp() {
        ArchRuleDefinition.noClasses()
                .should().dependOnClassesThat().resideInAnyPackage(PROCESS_ENGINE_PACKAGES)
                .because("VanillaBP is the only gateway to the process engine: reach the engine through the VanillaBP API in the workflow adapters")
                .check(productionClasses());
    }

    @Test
    void vanillaBpIsOnlyBoundInTheWorkflowAdapters() {
        ArchRuleDefinition.noClasses()
                .that().resideOutsideOfPackages(
                        "..adapter.inbound.workflow..", "..adapter.outbound.workflow..", "..adapter.process..")
                .should().dependOnClassesThat().resideInAPackage("io.vanillabp..")
                .because("Workflow tasks and the process service are bound in the workflow adapters; the workflow aggregate "
                        + "in adapter.process only declares what the BPMS gets to see")
                .check(productionClasses());
    }
}
