package io.miragon.common.architecture;

import com.tngtech.archunit.core.importer.ImportOption;

/**
 * Where the guardrail proofs (repository ADR-0005) find their fixtures. {@code fixture.hexagon} keeps every rule and
 * holds a case of each exception the rules make; each {@code fixture.violation.<suite>} package breaks every rule of
 * one suite with a class of its own.
 */
final class Fixtures {

    static final String CLEAN_HEXAGON = "io.miragon.common.architecture.fixture.hexagon";
    static final String ENGINE_PACKAGE = "io.miragon.common.architecture.fixture.engine..";
    static final String ENGINE_ADAPTER_PACKAGE = "..adapter.inbound.operaton..";

    /** The fixtures compile with the tests, so the proofs count every class as production code. */
    static final ImportOption AS_PRODUCTION_CODE = location -> true;

    private Fixtures() {
    }

    static String violationsOf(String suite) {
        return "io.miragon.common.architecture.fixture.violation." + suite;
    }
}
