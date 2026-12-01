package io.miragon.blueprint.adapter.process

import com.ninjasquad.springmockk.MockkBean
import io.micrometer.core.instrument.MeterRegistry
import io.miragon.blueprint.adapter.outbound.db.LeasingApplicationJpaRepository
import io.miragon.blueprint.application.port.inbound.SendSignatureReminderUseCase
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.mockk.verify
import io.vanillabp.bpmsdouble.DummyDeploymentService
import io.vanillabp.bpmsdouble.DummyTaskWiringSource
import io.vanillabp.integration.adapter.spi.workflowtask.BpmnTaskSpec
import io.vanillabp.integration.adapter.spi.workflowtask.TaskInvocationContext
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskOutcome
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.time.LocalDateTime
import java.util.UUID
import javax.sql.DataSource

/**
 * What VanillaBP 2 does when a BPMS delivers the same task twice. A BPMS which never learned the outcome of a task, because
 * the answer got lost, hands the task out again, and the handler would run a second time: a second mail, a second order.
 * VanillaBP writes a record of each delivery in the transaction of the handler and answers a repeated delivery from it,
 * without calling the handler (VanillaBP 1 left that to every handler, see the guards in the services).
 *
 * No cluster can be made to hand out a task twice on request, so VanillaBP's BPMS double plays the BPMS: the test
 * delivers tasks to the real handlers of the application, with delivery ids it chooses. The double ranks above the Camunda 8
 * adapter, which stays configured but has no cluster to reach (its address is one nobody listens at, so that a developer's
 * stack on `localhost:8080` is never touched). The double parses no model: [BpmsDouble] names the tasks of
 * the two processes.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = [
        "vanillabp.adapters.test.type=dummy",
        "vanillabp.prioritized-adapters=test,camunda8",
        "vanillabp.workflow-modules.bike-leasing.adapters.test.resources-location=classpath:/bpmn",
        // the adapter ranked second finds no cluster, and that is fine
        "vanillabp.adapters.camunda8.rest-address=http://localhost:1",
        "vanillabp.adapters.camunda8.grpc-address=http://localhost:1",
        "vanillabp.adapters.camunda8.startup-wait=PT0S",
        "vanillabp.adapters.camunda8.deployment-failure=warn",
        "vanillabp.adapters.camunda8.health-timeout=PT0S",
        // the Camunda client of the Spring SDK, which only Camunda Process Test brings in, has nothing to do here
        "spring.autoconfigure.exclude=io.camunda.client.spring.configuration.CamundaAutoConfiguration",
    ],
)
@ActiveProfiles("test")
@DirtiesContext
@Import(TaskDeliveryTest.BpmsDouble::class)
class TaskDeliveryTest {

    @Autowired
    private lateinit var context: ApplicationContext

    @Autowired
    private lateinit var aggregates: LeasingApplicationJpaRepository

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var meters: MeterRegistry

    @MockkBean(relaxed = true)
    private lateinit var sendSignatureReminderUseCase: SendSignatureReminderUseCase

    @Test
    fun `a task which the BPMS delivers twice runs its handler once`() {
        val id = storedApplication()
        val bpms = context.getBean("DummyAdapter_DeploymentService_test", DummyDeploymentService::class.java)

        // when: the BPMS delivers the same task twice
        val first = bpms.invokeTask(MODULE, PROCESS, delivery(id, "job-1"))
        val second = bpms.invokeTask(MODULE, PROCESS, delivery(id, "job-1"))

        // then: the handler ran once, and both deliveries were answered as done
        assertThat(first.kind()).isEqualTo(WorkflowTaskOutcome.Kind.COMPLETED)
        assertThat(second.kind()).isEqualTo(WorkflowTaskOutcome.Kind.COMPLETED)
        verify(exactly = 1) { sendSignatureReminderUseCase.sendSignatureReminder(any()) }
        // the record of the delivery exists once, and the repeated delivery was counted
        assertThat(deliveryRecordsOf(id)).isEqualTo(1)
        assertThat(deduplicatedDeliveries()).isEqualTo(1.0)
    }

    @Test
    fun `the next delivery of the same task of the same workflow is another task`() {
        val id = storedApplication()
        val bpms = context.getBean("DummyAdapter_DeploymentService_test", DummyDeploymentService::class.java)

        // when: two deliveries with different ids arrive, as for a process which reaches the task twice
        bpms.invokeTask(MODULE, PROCESS, delivery(id, "job-1"))
        bpms.invokeTask(MODULE, PROCESS, delivery(id, "job-2"))

        // then: the handler ran for both, and each has its record
        verify(exactly = 2) { sendSignatureReminderUseCase.sendSignatureReminder(any()) }
        assertThat(deliveryRecordsOf(id)).isEqualTo(2)
    }

    /**
     * One delivery of the reminder task, as the adapter of a BPMS builds it; the delivery id stays when the BPMS repeats it.
     * A BPMS never hands the same id out for two workflows (a job key is unique), and VanillaBP takes it for the sign of a
     * BPMS which was reset when it does, so the id of a delivery belongs to the application.
     */
    private fun delivery(id: ApplicationId, job: String): TaskInvocationContext {
        val deliveryId = "${id.value}/$job"
        return object : TaskInvocationContext {
            override fun getAdapterId(): String = "test"

            override fun getTaskDefinition(): String = ServiceTasks.MIRAVELO_SEND_REMINDER_MAIL

            override fun getWorkflowAggregateId(): String = id.value.toString()

            override fun getDeliveryId(): String = deliveryId
        }
    }

    private fun storedApplication(): ApplicationId {
        val application =
            LeasingApplication(
                id = ApplicationId.new(),
                customerName = CustomerName("Test Customer"),
                email = Email("test@example.com"),
                age = 35,
                monthlyNetIncome = 3500.0,
                bikeId = BikeId("BIKE-TEST"),
                status = LeasingStatus.RECEIVED,
                createdAt = LocalDateTime.now(),
            )
        aggregates.save(LeasingApplicationAggregate.of(application))
        return application.id
    }

    private fun deliveryRecordsOf(id: ApplicationId): Int =
        JdbcTemplate(dataSource)
            .queryForObject(
                "SELECT COUNT(*) FROM VANILLABP_TASK_DELIVERY WHERE AGGREGATE_ID = ?",
                Int::class.javaObjectType,
                id.value.toString(),
            )!!

    /** What VanillaBP counts when it answers a repeated delivery from the record: a rising rate means the BPMS hands out work again. */
    private fun deduplicatedDeliveries(): Double =
        meters.get("vanillabp.task.redeliveries.deduplicated").counters().sumOf { it.count() }

    /** Stands in for the BPMN models, which the double does not parse: the files, and the tasks of each process. */
    @TestConfiguration(proxyBeanMethods = false)
    class BpmsDouble {

        @Bean
        fun bikeLeasingModels(): DummyTaskWiringSource =
            object : DummyTaskWiringSource {

                override fun tasksOf(adapterId: String, workflowModuleId: String, bpmnProcessId: String): Collection<BpmnTaskSpec> =
                    when (bpmnProcessId) {
                        "bikeLeasingProcess" ->
                            listOf(
                                task(ServiceTasks.MIRAVELO_SEND_CONTRACT),
                                task(ServiceTasks.MIRAVELO_SEND_REMINDER_MAIL),
                                task(ServiceTasks.MIRAVELO_SEND_REJECTION),
                                task(ServiceTasks.MIRAVELO_ISSUE_INSURANCE_POLICY),
                                task(ServiceTasks.MIRAVELO_ORDER_BIKE),
                                task(ServiceTasks.MIRAVELO_ACTIVATE_LEASING),
                                task(ServiceTasks.MIRAVELO_CANCEL_CONTRACT),
                                task(ServiceTasks.MIRAVELO_CANCEL_POLICY),
                                task(ServiceTasks.MIRAVELO_SEND_CANCELLATION_CONFIRMATION),
                                BpmnTaskSpec.userTask("clarifyAlternative", "clarifyAlternative"),
                            )
                        "cancelBikeOrder" ->
                            listOf(
                                task(ServiceTasks.MIRAVELO_REQUEST_CANCELLATION),
                                task(ServiceTasks.MIRAVELO_BOOK_COSTS),
                                BpmnTaskSpec.userTask("clarifyReturn", "clarifyReturn"),
                            )
                        else -> emptyList()
                    }

                override fun executableProcessesOf(adapterId: String, workflowModuleId: String, filename: String): List<String> =
                    when (filename) {
                        "bike-leasing.bpmn" -> listOf("bikeLeasingProcess")
                        "cancel-bike-order.bpmn" -> listOf("cancelBikeOrder")
                        else -> emptyList()
                    }
            }

        private fun task(taskDefinition: String) = BpmnTaskSpec(taskDefinition, taskDefinition)
    }

    companion object {

        private const val MODULE = "bike-leasing"
        private const val PROCESS = "bikeLeasingProcess"

        // A database of its own: VanillaBP's delivery log lives in it, and the outbox of a context which is still around
        // would take work from the next one.
        @JvmStatic
        @DynamicPropertySource
        fun aDatabaseOfItsOwn(registry: DynamicPropertyRegistry) {
            val database = "jdbc:h2:mem:bikeleasing-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
            registry.add("spring.datasource.url") { database }
        }
    }
}
