package io.miragon.blueprint;

import io.miragon.common.architecture.EngineBoundaryArchitectureTest;
import io.miragon.common.architecture.ServiceArchitectureTest;
import java.util.List;
import org.junit.jupiter.api.Nested;

/**
 * Runs the reusable ArchUnit suite against this service's base package.
 * The rules live in the {@code common-architecture-tests} module.
 */
class ArchitectureTest extends ServiceArchitectureTest {

    @Override
    protected String rootPackage() {
        return "io.miragon.blueprint";
    }

    /**
     * Engine types stay in the engine adapters; the rest of the service reaches the engine through ports.
     * The engine's types are its external-task client and the REST client generated from its OpenAPI spec.
     */
    @Nested
    class EngineBoundary extends EngineBoundaryArchitectureTest {

        @Override
        protected String rootPackage() {
            return ArchitectureTest.this.rootPackage();
        }

        @Override
        protected List<String> enginePackages() {
            return List.of("org.operaton..");
        }

        @Override
        protected List<String> engineAdapterPackages() {
            return List.of(
                    "..adapter.inbound.operaton..",
                    "..adapter.outbound.engine..");
        }
    }
}
