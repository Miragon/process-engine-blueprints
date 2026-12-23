package io.miragon.common.architecture

import io.miragon.common.architecture.Fixtures.AS_PRODUCTION_CODE
import io.miragon.common.architecture.Fixtures.CLEAN_HEXAGON
import io.miragon.common.architecture.fixture.violation.naming.adapter.inbound.temporal.RentBikeHandler
import io.miragon.common.architecture.fixture.violation.naming.adapter.inbound.rest.BikeResource
import io.miragon.common.architecture.fixture.violation.naming.adapter.outbound.db.BikeDao
import io.miragon.common.architecture.fixture.violation.naming.application.port.inbound.BikeRental
import io.miragon.common.architecture.fixture.violation.naming.application.port.outbound.BikeStore
import io.miragon.common.architecture.fixture.violation.naming.application.service.BikeRentalManager
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** Every rule of [NamingConventionArchitectureTest] passes on the clean hexagon and reports its violation by name. */
class NamingConventionRulesFireTest {

    private val cleanHexagon = object : NamingConventionArchitectureTest(CLEAN_HEXAGON, AS_PRODUCTION_CODE) {}
    private val violations = object : NamingConventionArchitectureTest(Fixtures.violationsOf("naming"), AS_PRODUCTION_CODE) {}

    @Test
    fun `every rule passes on the clean hexagon`() {
        with(cleanHexagon.Ports()) {
            `inbound ports are use-cases or queries`()
            `outbound ports are ports or repositories`()
        }
        cleanHexagon.Application().`application services are services`()
        with(cleanHexagon.InboundAdapters()) {
            `rest adapters follow naming conventions`()
            `temporal adapters follow naming conventions`()
        }
        cleanHexagon.OutboundAdapters().`outbound adapters follow naming conventions`()
    }

    @Test
    fun `the inbound port rule reports a wrong suffix`() {
        assertThatThrownBy { violations.Ports().`inbound ports are use-cases or queries`() }
            .hasMessageContaining(BikeRental::class.java.name)
    }

    @Test
    fun `the outbound port rule reports a wrong suffix`() {
        assertThatThrownBy { violations.Ports().`outbound ports are ports or repositories`() }
            .hasMessageContaining(BikeStore::class.java.name)
    }

    @Test
    fun `the service rule reports a wrong suffix`() {
        assertThatThrownBy { violations.Application().`application services are services`() }
            .hasMessageContaining(BikeRentalManager::class.java.name)
    }

    @Test
    fun `the rest adapter rule reports a wrong suffix`() {
        assertThatThrownBy { violations.InboundAdapters().`rest adapters follow naming conventions`() }
            .hasMessageContaining(BikeResource::class.java.name)
    }

    @Test
    fun `the engine adapter rule reports a wrong suffix`() {
        assertThatThrownBy { violations.InboundAdapters().`temporal adapters follow naming conventions`() }
            .hasMessageContaining(RentBikeHandler::class.java.name)
    }

    @Test
    fun `the outbound adapter rule reports a wrong suffix`() {
        assertThatThrownBy { violations.OutboundAdapters().`outbound adapters follow naming conventions`() }
            .hasMessageContaining(BikeDao::class.java.name)
    }
}
