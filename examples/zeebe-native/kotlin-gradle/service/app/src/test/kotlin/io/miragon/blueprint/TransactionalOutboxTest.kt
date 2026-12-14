package io.miragon.blueprint

import io.camunda.client.CamundaClient
import io.camunda.client.api.command.CompleteUserTaskCommandStep1
import io.camunda.client.api.command.PublishMessageCommandStep1
import io.camunda.client.api.command.PublishMessageCommandStep1.PublishMessageCommandStep3
import io.camunda.client.api.response.CompleteUserTaskResponse
import io.camunda.client.api.response.PublishMessageResponse
import io.miragon.blueprint.adapter.outbound.zeebe.CamundaClientStub
import io.miragon.blueprint.application.port.inbound.SelectAlternativeUseCase
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.runs
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.BeforeEach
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
        fun camundaClientStub() = CamundaClientStub()

        @Bean
        fun camundaClient(stub: CamundaClientStub): CamundaClient = stub.client
    }

    @Autowired
    private lateinit var engine: CamundaClientStub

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

    @BeforeEach
    fun resetEngine() {
        clearMocks(engine.client)
        every { engine.client.close() } just runs
    }

    @Test
    fun `sends a command once its transaction has committed`() {
        // given
        val publish = publishCommand()

        // when
        inTransaction { process.correlateContractSigned(id) }

        // then: the message reaches the engine, and the delivered record is deleted
        await().atMost(Duration.ofSeconds(10)).untilAsserted {
            verify { publish.messageId("${id.value}-miravelo.contractSigned") }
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
            verify(exactly = 0) { engine.client.newPublishMessageCommand() }
        }
    }

    @Test
    fun `the engine hears of the chosen bike only after the decision is committed`() {
        // given: an application whose clarification is open
        applications.save(application())
        engine.openTasks(engine.userTask(7L))
        engine.taskVariables(7L, id.value.toString())
        val decisionSeenByEngine = AtomicReference<List<String>?>()
        val complete = mockk<CompleteUserTaskCommandStep1>()
        every { engine.client.newCompleteUserTaskCommand(7L) } returns complete
        every { complete.variables(any<Map<String, Any>>()) } returns complete
        every { complete.send() } answers {
            decisionSeenByEngine.set(readCommitted { payloadsOf(id) })
            engine.completedFuture(mockk<CompleteUserTaskResponse>())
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

    private fun publishCommand(): PublishMessageCommandStep3 {
        val name = mockk<PublishMessageCommandStep1>()
        val correlation = mockk<PublishMessageCommandStep1.PublishMessageCommandStep2>()
        val publish = mockk<PublishMessageCommandStep3>()
        every { engine.client.newPublishMessageCommand() } returns name
        every { name.messageName(any()) } returns correlation
        every { correlation.correlationKey(any()) } returns publish
        every { publish.messageId(any()) } returns publish
        every { publish.variables(any<Map<String, Any>>()) } returns publish
        every { publish.timeToLive(any()) } returns publish
        every { publish.send() } returns engine.completedFuture(mockk<PublishMessageResponse>())
        return publish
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
