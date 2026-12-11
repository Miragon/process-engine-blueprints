package io.miragon.blueprint;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests;
import io.miragon.common.architecture.EngineBoundaryArchitectureTest;
import io.miragon.common.architecture.ServiceArchitectureTest;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Runs the reusable ArchUnit suite against this service's base package.
 * The rules live in the {@code common-architecture-tests} module.
 *
 * <p>The job workers are transactional too: process-engine-worker writes its idempotency registry in the transaction
 * it opens around a worker (ADR-0017).
 */
class ArchitectureTest extends ServiceArchitectureTest {

    @Override
    protected String rootPackage() {
        return "io.miragon.blueprint";
    }

    @Override
    protected List<String> transactionalPackages() {
        return List.of("..application.service..", "..adapter.inbound.zeebe..");
    }

    /** Engine types stay in the engine adapters; the rest of the service reaches the engine through ports. */
    @Nested
    class EngineBoundary extends EngineBoundaryArchitectureTest {

        @Override
        protected String rootPackage() {
            return ArchitectureTest.this.rootPackage();
        }

        @Override
        protected List<String> enginePackages() {
            return List.of("dev.bpmcrafters.."); // io.camunda.. is banned everywhere, see the rule below
        }

        @Override
        protected List<String> engineAdapterPackages() {
            return List.of(
                    "..adapter.inbound.zeebe..",
                    "..adapter.outbound.zeebe..",
                    "..adapter.process..");
        }
    }

    /** What this blueprint shows: the service reaches the engine through the process-engine-api alone. */
    @Test
    @DisplayName("the service does not use the Camunda client directly")
    void theServiceDoesNotUseTheCamundaClientDirectly() {
        JavaClasses productionClasses = new ClassFileImporter()
                .withImportOption(new DoNotIncludeTests())
                .importPackages("io.miragon.blueprint");

        noClasses().should().dependOnClassesThat().resideInAPackage("io.camunda..").check(productionClasses);
    }
}
