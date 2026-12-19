package io.miragon.common.architecture;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.importer.ImportOption;
import io.miragon.common.architecture.fixture.violation.engine.application.service.EngineAwareService;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The rule of {@link EngineBoundaryArchitectureTest} passes on the clean hexagon and reports its violation by name. */
class EngineBoundaryRulesFireTest {

    @Test
    void theRulePassesOnTheCleanHexagon() {
        suiteFor(Fixtures.CLEAN_HEXAGON).engineTypesStayInTheEngineAdapters();
    }

    @Test
    void theRuleReportsAnEngineTypeOutsideTheEngineAdapters() {
        assertThatThrownBy(() -> suiteFor(Fixtures.violationsOf("engine")).engineTypesStayInTheEngineAdapters())
                .hasMessageContaining(EngineAwareService.class.getName());
    }

    private static EngineBoundaryArchitectureTest suiteFor(String rootPackage) {
        return new EngineBoundaryArchitectureTest() {
            @Override
            protected String rootPackage() {
                return rootPackage;
            }

            @Override
            protected List<String> enginePackages() {
                return List.of(Fixtures.ENGINE_PACKAGE);
            }

            @Override
            protected List<String> engineAdapterPackages() {
                return List.of(Fixtures.ENGINE_ADAPTER_PACKAGE);
            }

            @Override
            protected ImportOption productionCode() {
                return Fixtures.AS_PRODUCTION_CODE;
            }
        };
    }
}
