package io.miragon.blueprint

import com.ninjasquad.springmockk.MockkBean
import io.miragon.blueprint.application.port.inbound.SelectAlternativeUseCase
import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.Bike
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.miragon.blueprint.domain.leasing.testLeasingApplication
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.cibseven.rest.client.api.MessageApi
import org.cibseven.rest.client.api.ProcessInstanceApi
import org.cibseven.rest.client.api.TaskApi
import org.cibseven.rest.client.model.TaskWithAttachmentAndCommentDto
import org.cibseven.rest.client.model.VariableValueDto
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/**
 * The outbox end to end on H2, with a mocked engine client: what a use case tells the engine leaves its transaction
 * only when the transaction commits. It lives in the root package because it drives a use case and watches the
 * engine adapter, which no single layer may do.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class TransactionalOutboxTest {

    @MockkBean(relaxed = true)
    private lateinit var messageApi: MessageApi

    @MockkBean(relaxed = true)
    private lateinit var taskApi: TaskApi

    @MockkBean(relaxed = true)
    private lateinit var processInstanceApi: ProcessInstanceApi

    @Autowired
    private lateinit var process: LeasingProcess

    @Autowired
    private lateinit var selectAlternative: SelectAlternativeUseCase

    @Autowired
    private lateinit var applications: LeasingApplicationRepository

    @Autowired
    private lateinit var bikes: BikePortfolioRepository

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    private val id = ApplicationId(UUID.randomUUID())

    @Test
    fun `sends a command once its transaction has committed`() {
        // when
        inTransaction { process.correlateContractSigned(id) }

        // then: the message reaches the engine, and the delivered record is deleted
        await().atMost(Duration.ofSeconds(10)).untilAsserted {
            verify { messageApi.deliverMessageWithHttpInfo(match { it.businessKey == id.value.toString() }) }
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
            verify(exactly = 0) { messageApi.deliverMessageWithHttpInfo(match { it.businessKey == id.value.toString() }) }
        }
    }

    @Test
    fun `the engine moves on only after the alternative bike is committed`() {
        // given: an application whose clarification is open
        applications.save(testLeasingApplication(id = id, status = LeasingStatus.ORDERED))
        every {
            taskApi.getTasks(processInstanceBusinessKey = id.value.toString(), taskDefinitionKey = any())
        } returns listOf(TaskWithAttachmentAndCommentDto(id = "task-7"))
        val bikeSeenByEngine = AtomicReference<Bike?>()
        every { taskApi.completeWithHttpInfo("task-7", any()) } answers {
            bikeSeenByEngine.set(readCommitted { bikes.findByBikeId(BikeId("BIKE-ALT-1")) })
            mockk<ResponseEntity<Map<String, VariableValueDto>>>(relaxed = true)
        }

        // when: the clerk picks a new alternative bike
        selectAlternative.selectAlternative(
            SelectAlternativeUseCase.Command(id, alternativeFound = true, BikeId("BIKE-ALT-1"), "City Cruiser"),
        )

        // then: a worker the completion wakes up finds the bike
        await().atMost(Duration.ofSeconds(10)).untilAsserted {
            assertThat(bikeSeenByEngine.get()).isEqualTo(Bike(BikeId("BIKE-ALT-1"), "City Cruiser"))
        }
    }

    private fun inTransaction(work: (TransactionStatus) -> Unit) =
        TransactionTemplate(transactionManager).executeWithoutResult(work)

    private fun <T> readCommitted(read: () -> T): T? =
        TransactionTemplate(transactionManager)
            .apply { propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW }
            .execute { read() }

    private fun recordsOf(id: ApplicationId): Int? =
        jdbc.queryForObject("SELECT COUNT(*) FROM outbox_record WHERE record_key = ?", Int::class.java, id.value.toString())
}
