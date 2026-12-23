package io.miragon.common.architecture;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.importer.ImportOption;
import io.miragon.common.architecture.fixture.violation.transactions.adapter.outbound.db.TransactionalAdapter;
import io.miragon.common.architecture.fixture.violation.transactions.adapter.outbound.db.TransactionalMethodAdapter;
import io.miragon.common.architecture.fixture.violation.transactions.application.service.DontRollbackOnService;
import io.miragon.common.architecture.fixture.violation.transactions.application.service.NoRollbackMethodService;
import io.miragon.common.architecture.fixture.violation.transactions.application.service.NoRollbackService;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Every rule of {@link TransactionBoundaryArchitectureTest} passes on the clean hexagon and reports its violation by
 * name. */
class TransactionBoundaryRulesFireTest {

    private final TransactionBoundaryArchitectureTest cleanHexagon = suiteFor(Fixtures.CLEAN_HEXAGON);
    private final TransactionBoundaryArchitectureTest violations = suiteFor(Fixtures.violationsOf("transactions"));

    @Test
    void everyRulePassesOnTheCleanHexagon() {
        cleanHexagon.onlyApplicationServicesAreTransactional();
        cleanHexagon.onlyMethodsOfApplicationServicesAreTransactional();
        cleanHexagon.transactionalClassesRollBackOnEveryException();
        cleanHexagon.transactionalMethodsRollBackOnEveryException();
    }

    @Test
    void theClassRuleReportsATransactionalAdapter() {
        assertThatThrownBy(() -> violations.onlyApplicationServicesAreTransactional())
                .hasMessageContaining(TransactionalAdapter.class.getName());
    }

    @Test
    void theMethodRuleReportsATransactionalAdapterMethod() {
        assertThatThrownBy(() -> violations.onlyMethodsOfApplicationServicesAreTransactional())
                .hasMessageContaining(TransactionalMethodAdapter.class.getName());
    }

    @Test
    void theClassRollbackRuleReportsAnExceptionExemptedFromTheRollback() {
        assertThatThrownBy(() -> violations.transactionalClassesRollBackOnEveryException())
                .hasMessageContaining(NoRollbackService.class.getName())
                .hasMessageContaining(DontRollbackOnService.class.getName());
    }

    @Test
    void theMethodRollbackRuleReportsAnExceptionExemptedFromTheRollback() {
        assertThatThrownBy(() -> violations.transactionalMethodsRollBackOnEveryException())
                .hasMessageContaining(NoRollbackMethodService.class.getName());
    }

    private static TransactionBoundaryArchitectureTest suiteFor(String rootPackage) {
        return new TransactionBoundaryArchitectureTest() {
            @Override
            protected String rootPackage() {
                return rootPackage;
            }

            @Override
            protected List<String> transactionalPackages() {
                return List.of("..application.service..");
            }

            @Override
            protected ImportOption productionCode() {
                return Fixtures.AS_PRODUCTION_CODE;
            }
        };
    }
}
