package io.miragon.blueprint;

import io.miragon.common.architecture.EngineBoundaryArchitectureTest;
import io.miragon.common.architecture.ServiceArchitectureTest;
import java.util.List;
import org.junit.jupiter.api.Nested;

/**
 * Runs the reusable ArchUnit suite against this service's base package.
 * The rules live in the {@code common-architecture-tests} module.
 *
 * <p>The external-task workers are transactional too: process-engine-worker opens a transaction around a
 * {@code @Transactional} worker and completes its task in it, so the work and the completion commit together
 * (ADR-0016).
 */
class ArchitectureTest extends ServiceArchitectureTest {

    @Override
    protected String rootPackage() {
        return "io.miragon.blueprint";
    }

    @Override
    protected List<String> transactionalPackages() {
        return List.of("..application.service..", "..adapter.inbound.cibseven..");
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
            return List.of("org.cibseven..", "dev.bpmcrafters..");
        }

        @Override
        protected List<String> engineAdapterPackages() {
            return List.of(
                    "..adapter.inbound.cibseven..",
                    "..adapter.outbound.cibseven..",
                    "..adapter.process..");
        }
    }
}
