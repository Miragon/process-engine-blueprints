package io.miragon.common.architecture;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.importer.ImportOption;
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.inbound.rest.BikeStockController;
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.inbound.rest.RentAndFindBikeController;
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.outbound.db.RentalPersistenceAdapter;
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.outbound.mail.RentalMailAdapter;
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.process.BikeStatusMapper;
import io.miragon.common.architecture.fixture.violation.hexagon.adapter.web.BikePage;
import io.miragon.common.architecture.fixture.violation.hexagon.application.port.inbound.RentBikeCommand;
import io.miragon.common.architecture.fixture.violation.hexagon.application.port.outbound.BikeRentalRegistry;
import io.miragon.common.architecture.fixture.violation.hexagon.application.pricing.PriceCalculator;
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.BikeEventService;
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.RentAndFindBikeService;
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.ReturnBikeService;
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.SwapBikeService;
import io.miragon.common.architecture.fixture.violation.hexagon.config.CorsSettings;
import io.miragon.common.architecture.fixture.violation.hexagon.domain.BikeRanking;
import io.miragon.common.architecture.fixture.violation.hexagon.domain.Rental;
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.EngineClientService;
import io.miragon.common.architecture.fixture.violation.hexagon.application.service.WorkflowAwareService;
import org.junit.jupiter.api.Test;

/** Every rule of {@link HexagonalArchitectureTest} passes on the clean hexagon and reports its violation by name. */
class HexagonalArchitectureRulesFireTest {

    private final HexagonalArchitectureTest cleanHexagon = suiteFor(Fixtures.CLEAN_HEXAGON);
    private final HexagonalArchitectureTest violations = suiteFor(Fixtures.violationsOf("hexagon"));

    @Test
    void everyRulePassesOnTheCleanHexagon() {
        cleanHexagon.hexagonalArchitectureShouldBeRespected();
        cleanHexagon.domainLayerIsTechnologyNeutral();
        cleanHexagon.applicationPortsShouldBeInterfaces();
        cleanHexagon.portsShouldNotDependOnServices();
        cleanHexagon.applicationLayerOnlyOrchestrates();
        cleanHexagon.applicationClassesResideInServiceOrPortSubPackages();
        cleanHexagon.applicationServiceShouldImplementExactlyOneUseCase();
        cleanHexagon.applicationServiceShouldNotDependOnOtherApplicationServices();
        cleanHexagon.applicationServiceShouldNotUseAnyInboundPort();
        cleanHexagon.adapterClassesResideInInboundOrOutboundSubPackages();
        cleanHexagon.processAdapterHoldsOnlyTheGeneratedProcessApiAndTheEngineConfiguration();
        cleanHexagon.outAdaptersShouldNotReferenceInPorts();
        cleanHexagon.adaptersDoNotDependOnEachOther();
        cleanHexagon.inAdaptersShouldNotImplementOutPorts();
        cleanHexagon.inAdaptersShouldOnlyOfferOneUseCaseOrQuery();
        cleanHexagon.processEngineIsOnlyReachedThroughVanillaBp();
        cleanHexagon.vanillaBpIsOnlyBoundInTheWorkflowAdapters();
    }

    @Test
    void theLayersReportADomainClassThatReachesAnOutboundPort() {
        assertThatThrownBy(() -> violations.hexagonalArchitectureShouldBeRespected())
                .hasMessageContaining(BikeRanking.class.getName());
    }

    @Test
    void theLayersReportAClassOutsideEveryLayer() {
        assertThatThrownBy(() -> violations.hexagonalArchitectureShouldBeRespected())
                .hasMessageContaining(CorsSettings.class.getName())
                .hasMessageContaining(BikePage.class.getName());
    }

    @Test
    void theDomainRuleReportsAFrameworkType() {
        assertThatThrownBy(() -> violations.domainLayerIsTechnologyNeutral())
                .hasMessageContaining(Rental.class.getName());
    }

    @Test
    void thePortRuleReportsAClass() {
        assertThatThrownBy(() -> violations.applicationPortsShouldBeInterfaces())
                .hasMessageContaining(RentBikeCommand.class.getName());
    }

    @Test
    void thePortRuleReportsADependencyOnAService() {
        assertThatThrownBy(() -> violations.portsShouldNotDependOnServices())
                .hasMessageContaining(BikeRentalRegistry.class.getName());
    }

    @Test
    void theApplicationRuleReportsASpringTypeBesidesServiceAndTransactional() {
        assertThatThrownBy(() -> violations.applicationLayerOnlyOrchestrates())
                .hasMessageContaining(BikeEventService.class.getName());
    }

    @Test
    void theApplicationRuleReportsAPackageBesidesServiceAndPort() {
        assertThatThrownBy(() -> violations.applicationClassesResideInServiceOrPortSubPackages())
                .hasMessageContaining(PriceCalculator.class.getName());
    }

    @Test
    void theServiceRuleReportsAServiceWithTwoUseCases() {
        assertThatThrownBy(() -> violations.applicationServiceShouldImplementExactlyOneUseCase())
                .hasMessageContaining(RentAndFindBikeService.class.getSimpleName());
    }

    @Test
    void theServiceRuleReportsAServiceThatDependsOnAnother() {
        assertThatThrownBy(() -> violations.applicationServiceShouldNotDependOnOtherApplicationServices())
                .hasMessageContaining(ReturnBikeService.class.getName());
    }

    @Test
    void theServiceRuleReportsAServiceThatCallsAnInboundPort() {
        assertThatThrownBy(() -> violations.applicationServiceShouldNotUseAnyInboundPort())
                .hasMessageContaining(SwapBikeService.class.getName());
    }

    @Test
    void theAdapterRuleReportsAPackageBesidesInboundAndOutbound() {
        assertThatThrownBy(() -> violations.adapterClassesResideInInboundOrOutboundSubPackages())
                .hasMessageContaining(BikePage.class.getName());
    }

    @Test
    void theProcessAdapterRuleReportsHandWrittenCode() {
        assertThatThrownBy(() -> violations.processAdapterHoldsOnlyTheGeneratedProcessApiAndTheEngineConfiguration())
                .hasMessageContaining(BikeStatusMapper.class.getName());
    }

    @Test
    void theOutboundAdapterRuleReportsAUseCase() {
        assertThatThrownBy(() -> violations.outAdaptersShouldNotReferenceInPorts())
                .hasMessageContaining(RentalPersistenceAdapter.class.getName());
    }

    @Test
    void theAdapterRuleReportsAnAdapterThatDependsOnAnother() {
        assertThatThrownBy(() -> violations.adaptersDoNotDependOnEachOther())
                .hasMessageContaining(RentalMailAdapter.class.getName());
    }

    @Test
    void theInboundAdapterRuleReportsAnOutboundPort() {
        assertThatThrownBy(() -> violations.inAdaptersShouldNotImplementOutPorts())
                .hasMessageContaining(BikeStockController.class.getName());
    }

    @Test
    void theInboundAdapterRuleReportsTwoUseCases() {
        assertThatThrownBy(() -> violations.inAdaptersShouldOnlyOfferOneUseCaseOrQuery())
                .hasMessageContaining(RentAndFindBikeController.class.getName());
    }

    @Test
    void theEngineRuleReportsAnEngineClientOutsideVanillaBp() {
        assertThatThrownBy(() -> violations.processEngineIsOnlyReachedThroughVanillaBp())
                .hasMessageContaining(EngineClientService.class.getName());
    }

    @Test
    void theVanillaBpRuleReportsVanillaBpOutsideTheWorkflowAdapters() {
        assertThatThrownBy(() -> violations.vanillaBpIsOnlyBoundInTheWorkflowAdapters())
                .hasMessageContaining(WorkflowAwareService.class.getName());
    }

    private static HexagonalArchitectureTest suiteFor(String rootPackage) {
        return new HexagonalArchitectureTest() {
            @Override
            protected String rootPackage() {
                return rootPackage;
            }

            @Override
            protected ImportOption productionCode() {
                return Fixtures.AS_PRODUCTION_CODE;
            }
        };
    }
}
