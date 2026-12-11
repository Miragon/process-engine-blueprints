package io.miragon.blueprint.adapter.process

import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.miragon.blueprint.domain.leasing.LeasingStatus
import org.assertj.core.api.Assertions
import org.finos.fluxnova.bpm.engine.ProcessEngine
import org.finos.fluxnova.bpm.engine.RuntimeService
import org.finos.fluxnova.bpm.engine.test.assertions.bpmn.BpmnAwareTests.assertThat
import org.finos.fluxnova.bpm.engine.test.assertions.bpmn.BpmnAwareTests.execute
import org.finos.fluxnova.bpm.engine.test.assertions.bpmn.BpmnAwareTests.init
import org.finos.fluxnova.bpm.engine.test.assertions.bpmn.BpmnAwareTests.job
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import java.time.LocalDateTime

/**
 * Runs the out-of-stock order with the **real** use cases instead of mocks. The embedded engine and
 * the `@Transactional` services share one transaction. The order service answers `Unavailable` instead
 * of throwing, so the transaction is not marked rollback-only and the `bikeUnavailable` BPMN error the
 * delegate raises commits together with the bike the service stored — otherwise the order job would
 * fail into an incident. [BikeLeasingProcessTest] mocks the use cases and
 * therefore cannot see this.
 */
@SpringBootTest
@ActiveProfiles("test")
class BikeUnavailableTransactionTest {

    @Autowired
    private lateinit var process: LeasingProcess

    @Autowired
    private lateinit var repository: LeasingApplicationRepository

    @Autowired
    private lateinit var runtimeService: RuntimeService

    @Autowired
    private lateinit var processEngine: ProcessEngine

    @BeforeEach
    fun setUp() {
        init(processEngine)
    }

    @Test
    fun `bike unavailable - the BPMN error raised by the real order service is committed`() {
        // given
        // BIKE-OOS is on the simulated dealer's out-of-stock list
        val application =
            LeasingApplication.receive(
                id = ApplicationId.new(),
                customerName = CustomerName("Test Customer"),
                email = Email("test@example.com"),
                age = 35,
                monthlyNetIncome = 3500.0,
                bikeId = BikeId("BIKE-OOS"),
                createdAt = LocalDateTime.now(),
            )
        repository.save(application)
        process.submitRequest(application)
        val instance = runtimeService.findProcessInstance(application.id)

        // when
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        process.correlateContractSigned(application.id)
        execute(job(FlowNodes.EventContractSigned.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID, instance))
        execute(job(FlowNodes.GatewayJoin.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, instance)) // unavailable -> BPMN error -> clarify alternative

        // then
        assertThat(instance)
            .isWaitingAt(FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID)
            .hasPassed(FlowNodes.EventBikeUnavailable.ELEMENT_ID)
    }

    @Test
    fun `bike unavailable - the bike the process carries is stored when it is unavailable`() {
        // given
        // the stored application names another bike than the out-of-stock one the process carries
        val application =
            LeasingApplication.receive(
                id = ApplicationId.new(),
                customerName = CustomerName("Test Customer"),
                email = Email("test@example.com"),
                age = 35,
                monthlyNetIncome = 3500.0,
                bikeId = BikeId("BIKE-900"),
                createdAt = LocalDateTime.now(),
            )
        repository.save(application)
        process.submitRequest(application.selectAlternative(BikeId("BIKE-OOS")))
        val instance = runtimeService.findProcessInstance(application.id)

        // when
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        process.correlateContractSigned(application.id)
        execute(job(FlowNodes.EventContractSigned.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID, instance))
        execute(job(FlowNodes.GatewayJoin.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, instance)) // unavailable -> BPMN error -> clarify alternative

        // then
        Assertions.assertThat(repository.findById(application.id)?.bikeId).isEqualTo(BikeId("BIKE-OOS"))
    }

    @Test
    fun `bike unavailable - the alternative reaches the application through the process variable alone`() {
        // given
        val application =
            LeasingApplication.receive(
                id = ApplicationId.new(),
                customerName = CustomerName("Test Customer"),
                email = Email("test@example.com"),
                age = 35,
                monthlyNetIncome = 3500.0,
                bikeId = BikeId("BIKE-900"),
                createdAt = LocalDateTime.now(),
            )
        repository.save(application)
        process.submitRequest(application.selectAlternative(BikeId("BIKE-OOS")))
        val instance = runtimeService.findProcessInstance(application.id)
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        process.correlateContractSigned(application.id)
        execute(job(FlowNodes.EventContractSigned.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID, instance))
        execute(job(FlowNodes.GatewayJoin.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, instance)) // unavailable -> BPMN error -> clarify alternative

        // when
        process.completeAlternativeClarification(application.id, alternativeFound = true, bikeId = BikeId("BIKE-ALT"))
        execute(job(FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, instance))
        execute(job(FlowNodes.GatewayJoin.ELEMENT_ID, instance))

        // then
        val reordered = repository.findById(application.id)
        Assertions.assertThat(reordered?.bikeId).isEqualTo(BikeId("BIKE-ALT"))
        Assertions.assertThat(reordered?.status).isEqualTo(LeasingStatus.ORDERED)
    }
}
