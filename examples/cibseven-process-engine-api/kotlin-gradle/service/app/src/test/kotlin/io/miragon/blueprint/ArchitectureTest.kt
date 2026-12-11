package io.miragon.blueprint

import io.miragon.common.architecture.EngineBoundaryArchitectureTest
import io.miragon.common.architecture.ServiceArchitectureTest
import org.junit.jupiter.api.Nested

/**
 * Runs the reusable ArchUnit + Konsist suite against this service's base package.
 * The rules live in the `:service:common-architecture-tests` module.
 *
 * The external-task workers are transactional too: process-engine-worker opens a transaction around a `@Transactional`
 * worker and completes its task in it, so the work and the completion commit together (ADR-0016).
 */
class ArchitectureTest : ServiceArchitectureTest(
    rootPackage = "io.miragon.blueprint",
    transactionalPackages = listOf("..application.service..", "..adapter.inbound.cibseven.."),
) {

    /** Engine types stay in the engine adapters; the rest of the service reaches the engine through ports. */
    @Nested
    inner class EngineBoundary : EngineBoundaryArchitectureTest(
        rootPackage = "io.miragon.blueprint",
        enginePackages = listOf("org.cibseven..", "dev.bpmcrafters.."),
        engineAdapterPackages = listOf(
            "..adapter.inbound.cibseven..",
            "..adapter.outbound.cibseven..",
            "..adapter.process..",
        ),
    )
}
