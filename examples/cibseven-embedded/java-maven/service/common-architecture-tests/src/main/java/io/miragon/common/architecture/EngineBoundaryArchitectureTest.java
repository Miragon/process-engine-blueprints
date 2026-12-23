package io.miragon.common.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Keeps the process engine behind its adapters: engine types may appear only in the packages a service
 * names as its engine adapters. The rest of the service reaches the engine through ports, so swapping the
 * engine touches the adapters alone.
 *
 * <p>A service wires it in as a nested class of its {@code ArchitectureTest}, naming its engine's packages and
 * the packages allowed to use them:
 *
 * <pre>{@code
 * @Nested
 * class EngineBoundary extends EngineBoundaryArchitectureTest {
 *     protected String rootPackage() { return ArchitectureTest.this.rootPackage(); }
 *     protected List<String> enginePackages() { return List.of("org.cibseven.."); }
 *     protected List<String> engineAdapterPackages() {
 *         return List.of("..adapter.inbound.cibseven..", "..adapter.outbound.cibseven..");
 *     }
 * }
 * }</pre>
 */
public abstract class EngineBoundaryArchitectureTest {

    protected abstract String rootPackage();

    /**
     * Which classes count as production code. The guardrail proofs widen it to their fixtures, which compile with the
     * tests.
     */
    protected ImportOption productionCode() {
        return new ImportOption.DoNotIncludeTests();
    }

    /** The engine's packages, for example {@code org.cibseven..}. */
    protected abstract List<String> enginePackages();

    /** The packages allowed to use the engine's types, for example {@code ..adapter.inbound.cibseven..}. */
    protected abstract List<String> engineAdapterPackages();

    @Test
    void engineTypesStayInTheEngineAdapters() {
        JavaClasses productionClasses = new ClassFileImporter()
                .withImportOption(productionCode())
                .importPackages(rootPackage());

        noClasses()
                .that().resideOutsideOfPackages(engineAdapterPackages().toArray(String[]::new))
                .should().dependOnClassesThat().resideInAnyPackage(enginePackages().toArray(String[]::new))
                .because("engine types stay in the engine adapters: translate engine types and exceptions there,"
                        + " for example into NoSuchElementException or a domain type, and offer the rest of the"
                        + " service only ports")
                .check(productionClasses);
    }
}
