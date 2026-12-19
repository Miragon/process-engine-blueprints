package io.miragon.common.architecture

import DefaultPackageClass
import io.miragon.common.architecture.Fixtures.AS_PRODUCTION_CODE
import io.miragon.common.architecture.Fixtures.CLEAN_HEXAGON
import io.miragon.common.architecture.fixture.violation.coding.DisabledTest
import io.miragon.common.architecture.fixture.violation.coding.RootHelper
import io.miragon.common.architecture.fixture.violation.coding.invoice.Invoice
import io.miragon.common.architecture.fixture.violation.coding.report.ConsoleReport
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/**
 * Every rule of [BasicCodingGuidelinesTest] passes on the clean hexagon and reports its violation by name. The package
 * rule reads every class of the folder the fixtures compile into, so only the service's own architecture test shows it
 * clean.
 */
class BasicCodingGuidelinesRulesFireTest {

    private val cleanHexagon = object : BasicCodingGuidelinesTest(CLEAN_HEXAGON, AS_PRODUCTION_CODE) {}
    private val violations = object : BasicCodingGuidelinesTest(Fixtures.violationsOf("coding"), AS_PRODUCTION_CODE) {}

    @Test
    fun `every rule passes on the clean hexagon`() {
        with(cleanHexagon) {
            `the root package holds only the Spring Boot application`()
            `classes are free of cycles`()
            `production code does not use println or System out`()
            `tests are not disabled`()
        }
    }

    @Test
    fun `the package rule reports a class without a package`() {
        assertThatThrownBy { violations.`each class has package declaration`() }
            .hasMessageContaining(DefaultPackageClass::class.java.name)
    }

    @Test
    fun `the root package rule reports a class besides the application`() {
        assertThatThrownBy { violations.`the root package holds only the Spring Boot application`() }
            .hasMessageContaining(RootHelper::class.java.name)
    }

    @Test
    fun `the cycle rule reports two packages that depend on each other`() {
        assertThatThrownBy { violations.`classes are free of cycles`() }
            .hasMessageContaining(Invoice::class.java.name)
    }

    @Test
    fun `the println rule reports a println`() {
        assertThatThrownBy { violations.`production code does not use println or System out`() }
            .hasMessageContaining(ConsoleReport::class.java.name)
    }

    @Test
    fun `the disabled test rule reports a disabled test`() {
        assertThatThrownBy { violations.`tests are not disabled`() }
            .hasMessageContaining(DisabledTest::class.java.name)
    }
}
