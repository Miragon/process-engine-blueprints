package io.miragon.common.architecture;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.importer.ImportOption;
import io.miragon.common.architecture.fixture.violation.naming.adapter.inbound.fluxnova.RentBikeHandler;
import io.miragon.common.architecture.fixture.violation.naming.adapter.inbound.rest.BikeResource;
import io.miragon.common.architecture.fixture.violation.naming.adapter.outbound.db.BikeDao;
import io.miragon.common.architecture.fixture.violation.naming.application.port.inbound.BikeRental;
import io.miragon.common.architecture.fixture.violation.naming.application.port.outbound.BikeStore;
import io.miragon.common.architecture.fixture.violation.naming.application.service.BikeRentalManager;
import org.junit.jupiter.api.Test;

/** Every rule of {@link NamingConventionArchitectureTest} passes on the clean hexagon and reports its violation by name. */
class NamingConventionRulesFireTest {

    private final NamingConventionArchitectureTest cleanHexagon = suiteFor(Fixtures.CLEAN_HEXAGON);
    private final NamingConventionArchitectureTest violations = suiteFor(Fixtures.violationsOf("naming"));

    @Test
    void everyRulePassesOnTheCleanHexagon() {
        cleanHexagon.inboundPortsAreUseCasesOrQueries();
        cleanHexagon.outboundPortsArePortsOrRepositories();
        cleanHexagon.applicationServicesAreServices();
        cleanHexagon.restAdaptersFollowNamingConventions();
        cleanHexagon.fluxnovaAdaptersFollowNamingConventions();
        cleanHexagon.outboundAdaptersFollowNamingConventions();
    }

    @Test
    void theInboundPortRuleReportsAWrongSuffix() {
        assertThatThrownBy(() -> violations.inboundPortsAreUseCasesOrQueries())
                .hasMessageContaining(BikeRental.class.getName());
    }

    @Test
    void theOutboundPortRuleReportsAWrongSuffix() {
        assertThatThrownBy(() -> violations.outboundPortsArePortsOrRepositories())
                .hasMessageContaining(BikeStore.class.getName());
    }

    @Test
    void theServiceRuleReportsAWrongSuffix() {
        assertThatThrownBy(() -> violations.applicationServicesAreServices())
                .hasMessageContaining(BikeRentalManager.class.getName());
    }

    @Test
    void theRestAdapterRuleReportsAWrongSuffix() {
        assertThatThrownBy(() -> violations.restAdaptersFollowNamingConventions())
                .hasMessageContaining(BikeResource.class.getName());
    }

    @Test
    void theEngineAdapterRuleReportsAWrongSuffix() {
        assertThatThrownBy(() -> violations.fluxnovaAdaptersFollowNamingConventions())
                .hasMessageContaining(RentBikeHandler.class.getName());
    }

    @Test
    void theOutboundAdapterRuleReportsAWrongSuffix() {
        assertThatThrownBy(() -> violations.outboundAdaptersFollowNamingConventions())
                .hasMessageContaining(BikeDao.class.getName());
    }

    private static NamingConventionArchitectureTest suiteFor(String rootPackage) {
        return new NamingConventionArchitectureTest() {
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
