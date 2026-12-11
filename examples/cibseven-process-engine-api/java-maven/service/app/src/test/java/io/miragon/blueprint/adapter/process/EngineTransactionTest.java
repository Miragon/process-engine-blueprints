package io.miragon.blueprint.adapter.process;

import static org.assertj.core.api.Assertions.assertThat;

import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.CustomerName;
import io.miragon.blueprint.domain.leasing.Email;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import java.time.LocalDateTime;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.cibseven.bpm.engine.ProcessEngine;
import org.cibseven.bpm.engine.RuntimeService;
import org.cibseven.bpm.engine.spring.SpringProcessEngineConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The embedded engine shares the data source and the transaction manager of the service, and the engine commands run
 * on the caller's thread ({@code EngineApiConfiguration.engineCommandExecutor}). A use case and the engine command it
 * sends therefore commit or roll back together, which is why this example needs no outbox.
 */
@SpringBootTest
@ActiveProfiles("test")
class EngineTransactionTest {

    @Autowired
    private ProcessEngine processEngine;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private LeasingProcess process;

    @Autowired
    private RuntimeService runtimeService;

    @Test
    void theEngineWorksOnTheDataSourceAndInTheTransactionsOfTheService() {
        SpringProcessEngineConfiguration configuration =
                (SpringProcessEngineConfiguration) processEngine.getProcessEngineConfiguration();

        assertThat(configuration.getTransactionManager()).isSameAs(transactionManager);
        assertThat(((TransactionAwareDataSourceProxy) configuration.getDataSource()).getTargetDataSource())
                .isSameAs(dataSource);
    }

    @Test
    void aStartRolledBackWithItsTransactionLeavesNoProcessInstance() {
        // given
        LeasingApplication application = application();

        // when
        inTransaction(status -> {
            process.submitRequest(application);
            status.setRollbackOnly();
        });

        // then
        assertThat(instancesOf(application.id())).isZero();
    }

    @Test
    void aStartCommittedWithItsTransactionStartsTheProcess() {
        // given
        LeasingApplication application = application();

        // when
        inTransaction(status -> process.submitRequest(application));

        // then
        assertThat(instancesOf(application.id())).isOne();
        deleteProcessInstancesOf(application.id());
    }

    private void deleteProcessInstancesOf(ApplicationId id) {
        runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(id.value().toString()).list()
                .forEach(instance -> runtimeService.deleteProcessInstance(
                        instance.getId(), "leaves no process instance to the other tests"));
    }

    private void inTransaction(Consumer<TransactionStatus> work) {
        new TransactionTemplate(transactionManager).executeWithoutResult(work);
    }

    private long instancesOf(ApplicationId id) {
        return runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(id.value().toString()).count();
    }

    private static LeasingApplication application() {
        return LeasingApplication.receive(
                ApplicationId.newId(),
                new CustomerName("Test Customer"),
                new Email("test@example.com"),
                35,
                3500.0,
                new BikeId("BIKE-900"),
                LocalDateTime.now());
    }
}
