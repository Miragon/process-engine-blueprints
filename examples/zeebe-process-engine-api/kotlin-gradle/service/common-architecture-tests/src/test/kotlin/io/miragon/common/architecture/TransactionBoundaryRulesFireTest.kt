package io.miragon.common.architecture

import io.miragon.common.architecture.Fixtures.AS_PRODUCTION_CODE
import io.miragon.common.architecture.Fixtures.CLEAN_HEXAGON
import io.miragon.common.architecture.fixture.violation.transactions.adapter.outbound.db.TransactionalAdapter
import io.miragon.common.architecture.fixture.violation.transactions.adapter.outbound.db.TransactionalMethodAdapter
import io.miragon.common.architecture.fixture.violation.transactions.application.service.DontRollbackOnService
import io.miragon.common.architecture.fixture.violation.transactions.application.service.NoRollbackMethodService
import io.miragon.common.architecture.fixture.violation.transactions.application.service.NoRollbackService
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** Every rule of [TransactionBoundaryArchitectureTest] passes on the clean hexagon and reports its violation by name. */
class TransactionBoundaryRulesFireTest {

    private val cleanHexagon = suiteFor(CLEAN_HEXAGON)
    private val violations = suiteFor(Fixtures.violationsOf("transactions"))

    @Test
    fun `every rule passes on the clean hexagon`() {
        with(cleanHexagon) {
            `only application services are transactional`()
            `only methods of application services are transactional`()
            `transactional classes roll back on every exception`()
            `transactional methods roll back on every exception`()
        }
    }

    @Test
    fun `the class rule reports a transactional adapter`() {
        assertThatThrownBy { violations.`only application services are transactional`() }
            .hasMessageContaining(TransactionalAdapter::class.java.name)
    }

    @Test
    fun `the method rule reports a transactional adapter method`() {
        assertThatThrownBy { violations.`only methods of application services are transactional`() }
            .hasMessageContaining(TransactionalMethodAdapter::class.java.name)
    }

    @Test
    fun `the class rollback rule reports an exception exempted from the rollback`() {
        assertThatThrownBy { violations.`transactional classes roll back on every exception`() }
            .hasMessageContaining(NoRollbackService::class.java.name)
            .hasMessageContaining(DontRollbackOnService::class.java.name)
    }

    @Test
    fun `the method rollback rule reports an exception exempted from the rollback`() {
        assertThatThrownBy { violations.`transactional methods roll back on every exception`() }
            .hasMessageContaining(NoRollbackMethodService::class.java.name)
    }

    private fun suiteFor(rootPackage: String) =
        object : TransactionBoundaryArchitectureTest(rootPackage, listOf("..application.service.."), AS_PRODUCTION_CODE) {}
}
