package io.miragon.blueprint

import io.miragon.common.architecture.EngineBoundaryArchitectureTest
import io.miragon.common.architecture.ServiceArchitectureTest
import org.junit.jupiter.api.Nested

/**
 * Runs the reusable ArchUnit + Konsist suite against this service's base package.
 * The rules live in the `:service:common-architecture-tests` module.
 */
class ArchitectureTest : ServiceArchitectureTest("io.miragon.blueprint") {

    /**
     * Engine types stay in the engine adapters; the rest of the service reaches the engine through ports.
     * The engine's types are its external-task client and the REST client generated from its OpenAPI spec.
     */
    @Nested
    inner class EngineBoundary : EngineBoundaryArchitectureTest(
        rootPackage = "io.miragon.blueprint",
        enginePackages = listOf("org.operaton.."),
        engineAdapterPackages = listOf(
            "..adapter.inbound.operaton..",
            "..adapter.outbound.engine..",
        ),
    )
}
