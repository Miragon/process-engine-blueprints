package io.miragon.blueprint

import com.ninjasquad.springmockk.MockkBean
import dev.bpmcrafters.processengineapi.Empty
import dev.bpmcrafters.processengineapi.correlation.CorrelationApi
import dev.bpmcrafters.processengineapi.task.TaskInformation
import dev.bpmcrafters.processengineapi.task.UserTaskCompletionApi
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport
import io.camunda.client.CamundaClient
import io.miragon.blueprint.application.port.inbound.SelectAlternativeUseCase
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicReference

/**
 * The outbox end to end on H2, with a mocked engine: what a use case tells the engine leaves its transaction only
 * when the transaction commits. It lives in the root package because it drives a use case and watches the engine
 * adapter, which no single layer may do.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = ["spring.autoconfigure.exclude=io.camunda.client.spring.configuration.CamundaAutoConfiguration"],
)
@ActiveProfiles("test")
class TransactionalOutboxTest {

    @TestConfiguration
    class MockEngineConfiguration {
        @Bean
        fun camundaClient(): CamundaClient = mockk(relaxed = true)
    }

    @MockkBean
    private lateinit var correlationApi: CorrelationApi

    @MockkBean
    private lateinit var userTaskSupport: UserTaskSupport

    @MockkBean
    private lateinit var userTaskCompletionApi: UserTaskCompletionApi

    @Autowired
    private lateinit var process: LeasingProcess

    @Autowired
    private lateinit var selectAlternative: SelectAlternativeUseCase

    @Autowired
    private lateinit var applications: LeasingApplicationRepository

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    private val id = ApplicationId.new()

    @Test
    fun `sends a command once its transaction has committed`() {
        // given
        every { correlationApi.correlateMessage(any()) } returns CompletableFuture.completedFuture(Empty)

        // when
        inTransaction { process.correlateContractSigned(id) }

        // then: the message reaches the engine, and the delivered record is deleted
        await().atMost(Duration.ofSeconds(10)).untilAsserted {
            verify { correlationApi.correlateMessage(match { it.correlation.get().correlationKey == id.value.toString() }) }
            assertThat(recordsOf(id)).isZero()
        }
    }

    @Test
    fun `sends nothing when the transaction rolls back`() {
        // when
        inTransaction { status ->
            process.correlateContractSigned(id)
            status.setRollbackOnly()
        }

        // then: no record is left, and the engine hears nothing
        assertThat(recordsOf(id)).isZero()
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(2)).untilAsserted {
            verify(exactly = 0) { correlationApi.correlateMessage(any()) }
        }
    }

    @Test
    fun `the engine hears of the chosen bike only after the decision is committed`() {
        // given: an application whose clarification is open
        applications.save(application())
        every { userTaskSupport.getAllTasks() } returns
            listOf(TaskInformation("task-7", mapOf("activityId" to "userTask_clarifyAlternative")))
        every { userTaskSupport.getPayload("task-7") } returns mapOf("applicationId" to id.value.toString())
        val decisionSeenByEngine = AtomicReference<List<String>?>()
        every { userTaskCompletionApi.completeTask(any()) } answers {
            decisionSeenByEngine.set(readCommitted { payloadsOf(id) })
            CompletableFuture.completedFuture(Empty)
        }

        // when: the clerk picks an alternative bike of the catalogue
        selectAlternative.selectAlternative(
            SelectAlternativeUseCase.Command(id, alternativeFound = true, BikeId("BIKE-800")),
        )

        // then: when the engine is called, the decision naming the bike is already committed
        await().atMost(Duration.ofSeconds(10)).untilAsserted {
            assertThat(decisionSeenByEngine.get()).anyMatch { it.contains("BIKE-800") }
        }
    }

    private fun inTransaction(work: (TransactionStatus) -> Unit) =
        TransactionTemplate(transactionManager).executeWithoutResult(work)

    private fun <T> readCommitted(read: () -> T): T? =
        TransactionTemplate(transactionManager)
            .apply { propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW }
            .execute { read() }

    private fun payloadsOf(id: ApplicationId): List<String> =
        jdbc
            .queryForList("SELECT payload FROM outbox_record WHERE record_key = ?", String::class.java, id.value.toString())
            .filterNotNull()

    private fun recordsOf(id: ApplicationId): Int? =
        jdbc.queryForObject("SELECT COUNT(*) FROM outbox_record WHERE record_key = ?", Int::class.java, id.value.toString())

    private fun application() =
        LeasingApplication(
            id = id,
            customerName = CustomerName("Test Customer"),
            email = Email("test@example.com"),
            age = 35,
            monthlyNetIncome = 3500.0,
            bikeId = BikeId("BIKE-OOS"),
            status = LeasingStatus.ORDERED,
            createdAt = LocalDateTime.now(),
        )
}
