package io.miragon.blueprint.adapter.process

import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.miragon.blueprint.domain.leasing.LeasingApplication
import org.assertj.core.api.Assertions.assertThat
import org.cibseven.bpm.engine.ProcessEngine
import org.cibseven.bpm.engine.RuntimeService
import org.cibseven.bpm.engine.spring.SpringProcessEngineConfiguration
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime
import javax.sql.DataSource

/**
 * The embedded engine shares the data source and the transaction manager of the service, and the engine commands run
 * on the caller's thread (`EngineApiConfiguration.engineCommandExecutor`). A use case and the engine command it sends
 * therefore commit or roll back together, which is why this example needs no outbox.
 */
@SpringBootTest
@ActiveProfiles("test")
class EngineTransactionTest {

    @Autowired
    private lateinit var processEngine: ProcessEngine

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var process: LeasingProcess

    @Autowired
    private lateinit var runtimeService: RuntimeService

    @Test
    fun `the engine works on the data source and in the transactions of the service`() {
        val configuration = processEngine.processEngineConfiguration as SpringProcessEngineConfiguration

        assertThat(configuration.transactionManager).isSameAs(transactionManager)
        assertThat((configuration.dataSource as TransactionAwareDataSourceProxy).targetDataSource).isSameAs(dataSource)
    }

    @Test
    fun `a start rolled back with its transaction leaves no process instance`() {
        // given
        val application = application()

        // when
        inTransaction { status ->
            process.submitRequest(application)
            status.setRollbackOnly()
        }

        // then
        assertThat(instancesOf(application.id)).isZero()
    }

    @Test
    fun `a start committed with its transaction starts the process`() {
        // given
        val application = application()

        // when
        inTransaction { process.submitRequest(application) }

        // then
        assertThat(instancesOf(application.id)).isOne()
        deleteProcessInstancesOf(application.id)
    }

    private fun deleteProcessInstancesOf(id: ApplicationId) =
        runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(id.value.toString()).list()
            .forEach { runtimeService.deleteProcessInstance(it.id, "leaves no process instance to the other tests") }

    private fun inTransaction(work: (TransactionStatus) -> Unit) =
        TransactionTemplate(transactionManager).executeWithoutResult(work)

    private fun instancesOf(id: ApplicationId): Long =
        runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(id.value.toString()).count()

    private fun application() =
        LeasingApplication.receive(
            id = ApplicationId.new(),
            customerName = CustomerName("Test Customer"),
            email = Email("test@example.com"),
            age = 35,
            monthlyNetIncome = 3500.0,
            bikeId = BikeId("BIKE-900"),
            createdAt = LocalDateTime.now(),
        )
}
