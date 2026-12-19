package io.miragon.common.architecture;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.importer.ImportOption;
import io.miragon.common.architecture.fixture.violation.coding.DisabledTest;
import io.miragon.common.architecture.fixture.violation.coding.RootHelper;
import io.miragon.common.architecture.fixture.violation.coding.invoice.Invoice;
import io.miragon.common.architecture.fixture.violation.coding.report.ConsoleReport;
import org.junit.jupiter.api.Test;

/** Every rule of {@link BasicCodingGuidelinesTest} passes on the clean hexagon and reports its violation by name. The
 * package rule reads every class of the folder the fixtures compile into, so only the service's own architecture test
 * shows it clean. */
class BasicCodingGuidelinesRulesFireTest {

    /** A class without a package, which Java code in a package cannot import. */
    private static final String DEFAULT_PACKAGE_CLASS = "DefaultPackageClass";

    private final BasicCodingGuidelinesTest cleanHexagon = suiteFor(Fixtures.CLEAN_HEXAGON);
    private final BasicCodingGuidelinesTest violations = suiteFor(Fixtures.violationsOf("coding"));

    @Test
    void everyRulePassesOnTheCleanHexagon() {
        cleanHexagon.theRootPackageHoldsOnlyTheSpringBootApplication();
        cleanHexagon.classesAreFreeOfCycles();
        cleanHexagon.productionCodeDoesNotUsePrintlnOrSystemOut();
        cleanHexagon.testsAreNotDisabled();
    }

    @Test
    void thePackageRuleReportsAClassWithoutAPackage() {
        assertThatThrownBy(() -> violations.eachClassHasPackageDeclaration())
                .hasMessageContaining(DEFAULT_PACKAGE_CLASS);
    }

    @Test
    void theRootPackageRuleReportsAClassBesidesTheApplication() {
        assertThatThrownBy(() -> violations.theRootPackageHoldsOnlyTheSpringBootApplication())
                .hasMessageContaining(RootHelper.class.getName());
    }

    @Test
    void theCycleRuleReportsTwoPackagesThatDependOnEachOther() {
        assertThatThrownBy(() -> violations.classesAreFreeOfCycles())
                .hasMessageContaining(Invoice.class.getName());
    }

    @Test
    void thePrintlnRuleReportsAPrintln() {
        assertThatThrownBy(() -> violations.productionCodeDoesNotUsePrintlnOrSystemOut())
                .hasMessageContaining(ConsoleReport.class.getName());
    }

    @Test
    void theDisabledTestRuleReportsADisabledTest() {
        assertThatThrownBy(() -> violations.testsAreNotDisabled())
                .hasMessageContaining(DisabledTest.class.getName());
    }

    private static BasicCodingGuidelinesTest suiteFor(String rootPackage) {
        return new BasicCodingGuidelinesTest() {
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
