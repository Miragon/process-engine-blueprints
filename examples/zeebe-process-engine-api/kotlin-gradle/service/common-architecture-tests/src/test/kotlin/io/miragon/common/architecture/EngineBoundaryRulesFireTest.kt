package io.miragon.common.architecture

import io.miragon.common.architecture.Fixtures.AS_PRODUCTION_CODE
import io.miragon.common.architecture.Fixtures.CLEAN_HEXAGON
import io.miragon.common.architecture.fixture.violation.engine.application.service.EngineAwareService
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** The rule of [EngineBoundaryArchitectureTest] passes on the clean hexagon and reports its violation by name. */
class EngineBoundaryRulesFireTest {

    @Test
    fun `the rule passes on the clean hexagon`() {
        suiteFor(CLEAN_HEXAGON).`engine types stay in the engine adapters`()
    }

    @Test
    fun `the rule reports an engine type outside the engine adapters`() {
        assertThatThrownBy { suiteFor(Fixtures.violationsOf("engine")).`engine types stay in the engine adapters`() }
            .hasMessageContaining(EngineAwareService::class.java.name)
    }

    private fun suiteFor(rootPackage: String) =
        object : EngineBoundaryArchitectureTest(
            rootPackage = rootPackage,
            enginePackages = listOf(Fixtures.ENGINE_PACKAGE),
            engineAdapterPackages = listOf(Fixtures.ENGINE_ADAPTER_PACKAGE),
            productionCode = AS_PRODUCTION_CODE,
        ) {}
}
