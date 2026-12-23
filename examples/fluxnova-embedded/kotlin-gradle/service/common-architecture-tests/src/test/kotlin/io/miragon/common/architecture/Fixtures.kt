package io.miragon.common.architecture

import com.tngtech.archunit.core.importer.ImportOption

/**
 * Where the guardrail proofs (repository ADR-0005) find their fixtures. `fixture.hexagon` keeps every rule and holds
 * a case of each exception the rules make; each `fixture.violation.<suite>` package breaks every rule of one suite
 * with a class of its own.
 */
internal object Fixtures {
    const val CLEAN_HEXAGON = "io.miragon.common.architecture.fixture.hexagon"
    const val ENGINE_PACKAGE = "io.miragon.common.architecture.fixture.engine.."
    const val ENGINE_ADAPTER_PACKAGE = "..adapter.inbound.fluxnova.."

    fun violationsOf(suite: String) = "io.miragon.common.architecture.fixture.violation.$suite"

    /** The fixtures compile with the tests, so the proofs count every class as production code. */
    val AS_PRODUCTION_CODE = ImportOption { true }
}
