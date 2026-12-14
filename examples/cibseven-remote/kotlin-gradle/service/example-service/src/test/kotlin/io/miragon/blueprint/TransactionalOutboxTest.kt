package io.miragon.blueprint

import com.ninjasquad.springmockk.MockkBean
import io.miragon.blueprint.application.port.inbound.SelectAlternativeUseCase
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.miragon.blueprint.domain.leasing.testLeasingApplication
import io.mockk.every
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.awaitility.Awaitility.await
import org.cibseven.rest.client.api.MessageApi
import org.cibseven.rest.client.api.ProcessInstanceApi
import org.cibseven.rest.client.api.TaskApi
import org.cibseven.rest.client.model.TaskWithAttachmentAndCommentDto
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.util.UUID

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
    fun `an unknown alternative bike sends nothing to the engine`() {
        // given: an application whose clarification is open
        applications.save(testLeasingApplication(id = id, status = LeasingStatus.ORDERED))
        every {
            taskApi.getTasks(processInstanceBusinessKey = id.value.toString(), taskDefinitionKey = any())
        } returns listOf(TaskWithAttachmentAndCommentDto(id = "task-7"))

        // when: the clerk picks a bike the catalogue does not know
        val command = SelectAlternativeUseCase.Command(id, alternativeFound = true, BikeId("BIKE-UNKNOWN"))
        assertThatThrownBy { selectAlternative.selectAlternative(command) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Unknown bike BIKE-UNKNOWN")

        // then: no record is left, and the task stays open
        assertThat(recordsOf(id)).isZero()
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(2)).untilAsserted {
            verify(exactly = 0) { taskApi.completeWithHttpInfo("task-7", any()) }
        }
    }

    private fun inTransaction(work: (TransactionStatus) -> Unit) =
        TransactionTemplate(transactionManager).executeWithoutResult(work)

    private fun recordsOf(id: ApplicationId): Int? =
        jdbc.queryForObject("SELECT COUNT(*) FROM outbox_record WHERE record_key = ?", Int::class.java, id.value.toString())
}
