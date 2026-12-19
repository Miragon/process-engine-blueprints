package io.miragon.common.architecture

import io.miragon.common.architecture.Fixtures.AS_PRODUCTION_CODE
import io.miragon.common.architecture.Fixtures.CLEAN_HEXAGON
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.inbound.rest.BikeStockController
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.inbound.rest.RentAndFindBikeController
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.outbound.db.RentalPersistenceAdapter
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.outbound.mail.RentalMailAdapter
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.process.BikeStatusMapper
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.web.BikePage
import io.miragon.common.architecture.fixture.violation.hexagon.application.port.inbound.RentBikeCommand
import io.miragon.common.architecture.fixture.violation.hexagon.application.port.outbound.BikeRentalRegistry
import io.miragon.common.architecture.fixture.violation.hexagon.application.pricing.PriceCalculator
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.BikeEventService
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.RentAndFindBikeService
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.ReturnBikeService
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.SwapBikeService
import io.miragon.common.architecture.fixture.violation.hexagon.config.CorsSettings
import io.miragon.common.architecture.fixture.violation.hexagon.domain.BikeRanking
import io.miragon.common.architecture.fixture.violation.hexagon.domain.Rental
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.EngineClientService
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.WorkflowAwareService
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** Every rule of [HexagonalArchitectureTest] passes on the clean hexagon and reports its violation by name. */
class HexagonalArchitectureRulesFireTest {

    private val cleanHexagon = object : HexagonalArchitectureTest(CLEAN_HEXAGON, AS_PRODUCTION_CODE) {}
    private val violations = object : HexagonalArchitectureTest(Fixtures.violationsOf("hexagon"), AS_PRODUCTION_CODE) {}

    @Test
    fun `every rule passes on the clean hexagon`() {
        cleanHexagon.`hexagonal architecture should be respected`()
        cleanHexagon.DomainTests().`domain layer is technology neutral`()
        with(cleanHexagon.GeneralPortTests()) {
            `application ports should be interfaces`()
            `ports should not depend on services`()
        }
        with(cleanHexagon.ApplicationTests()) {
            `application layer only orchestrates`()
            `application classes reside in service or port sub-packages`()
            `application service should implement exactly one use-case`()
            `application service should not depends on other application services`()
            `application service should not use any inbound port`()
        }
        with(cleanHexagon.AdapterTests()) {
            `adapter classes reside in inbound or outbound sub-packages`()
            `process adapter holds only the generated process API and the engine configuration`()
            `out adapters should not reference in ports`()
            `adapters do not depend on each other`()
            `in adapters should not implement out ports`()
            `in adapters should only offer one use-case or query`()
        }
        with(cleanHexagon.ProcessEngineTests()) {
            `process engine is only reached through VanillaBP`()
            `VanillaBP is only bound in the workflow adapters`()
        }
    }

    @Test
    fun `the layers report a domain class that reaches an outbound port`() {
        assertThatThrownBy { violations.`hexagonal architecture should be respected`() }
            .hasMessageContaining(BikeRanking::class.java.name)
    }

    @Test
    fun `the layers report a class outside every layer`() {
        assertThatThrownBy { violations.`hexagonal architecture should be respected`() }
            .hasMessageContaining(CorsSettings::class.java.name)
            .hasMessageContaining(BikePage::class.java.name)
    }

    @Test
    fun `the domain rule reports a framework type`() {
        assertThatThrownBy { violations.DomainTests().`domain layer is technology neutral`() }
            .hasMessageContaining(Rental::class.java.name)
    }

    @Test
    fun `the port rule reports a class`() {
        assertThatThrownBy { violations.GeneralPortTests().`application ports should be interfaces`() }
            .hasMessageContaining(RentBikeCommand::class.java.name)
    }

    @Test
    fun `the port rule reports a dependency on a service`() {
        assertThatThrownBy { violations.GeneralPortTests().`ports should not depend on services`() }
            .hasMessageContaining(BikeRentalRegistry::class.java.name)
    }

    @Test
    fun `the application rule reports a Spring type besides Service and Transactional`() {
        assertThatThrownBy { violations.ApplicationTests().`application layer only orchestrates`() }
            .hasMessageContaining(BikeEventService::class.java.name)
    }

    @Test
    fun `the application rule reports a package besides service and port`() {
        assertThatThrownBy { violations.ApplicationTests().`application classes reside in service or port sub-packages`() }
            .hasMessageContaining(PriceCalculator::class.java.name)
    }

    @Test
    fun `the service rule reports a service with two use cases`() {
        assertThatThrownBy { violations.ApplicationTests().`application service should implement exactly one use-case`() }
            .hasMessageContaining(RentAndFindBikeService::class.java.simpleName)
    }

    @Test
    fun `the service rule reports a service that depends on another`() {
        assertThatThrownBy { violations.ApplicationTests().`application service should not depends on other application services`() }
            .hasMessageContaining(ReturnBikeService::class.java.name)
    }

    @Test
    fun `the service rule reports a service that calls an inbound port`() {
        assertThatThrownBy { violations.ApplicationTests().`application service should not use any inbound port`() }
            .hasMessageContaining(SwapBikeService::class.java.name)
    }

    @Test
    fun `the adapter rule reports a package besides inbound and outbound`() {
        assertThatThrownBy { violations.AdapterTests().`adapter classes reside in inbound or outbound sub-packages`() }
            .hasMessageContaining(BikePage::class.java.name)
    }

    @Test
    fun `the process adapter rule reports hand-written code`() {
        assertThatThrownBy {
            violations.AdapterTests().`process adapter holds only the generated process API and the engine configuration`()
        }.hasMessageContaining(BikeStatusMapper::class.java.name)
    }

    @Test
    fun `the outbound adapter rule reports a use case`() {
        assertThatThrownBy { violations.AdapterTests().`out adapters should not reference in ports`() }
            .hasMessageContaining(RentalPersistenceAdapter::class.java.name)
    }

    @Test
    fun `the adapter rule reports an adapter that depends on another`() {
        assertThatThrownBy { violations.AdapterTests().`adapters do not depend on each other`() }
            .hasMessageContaining(RentalMailAdapter::class.java.name)
    }

    @Test
    fun `the inbound adapter rule reports an outbound port`() {
        assertThatThrownBy { violations.AdapterTests().`in adapters should not implement out ports`() }
            .hasMessageContaining(BikeStockController::class.java.name)
    }

    @Test
    fun `the inbound adapter rule reports two use cases`() {
        assertThatThrownBy { violations.AdapterTests().`in adapters should only offer one use-case or query`() }
            .hasMessageContaining(RentAndFindBikeController::class.java.name)
    }

    @Test
    fun `the engine rule reports an engine client outside VanillaBP`() {
        assertThatThrownBy { violations.ProcessEngineTests().`process engine is only reached through VanillaBP`() }
            .hasMessageContaining(EngineClientService::class.java.name)
    }

    @Test
    fun `the VanillaBP rule reports VanillaBP outside the workflow adapters`() {
        assertThatThrownBy { violations.ProcessEngineTests().`VanillaBP is only bound in the workflow adapters`() }
            .hasMessageContaining(WorkflowAwareService::class.java.name)
    }
}
