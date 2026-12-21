package io.miragon.blueprint.adapter.process

import com.ninjasquad.springmockk.MockkBean
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.application.port.inbound.ActivateLeasingUseCase
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase
import io.miragon.blueprint.application.port.inbound.CancelContractUseCase
import io.miragon.blueprint.application.port.inbound.CancelInsurancePolicyUseCase
import io.miragon.blueprint.application.port.inbound.IssueInsurancePolicyUseCase
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response
import io.miragon.blueprint.application.port.inbound.RejectApplicationUseCase
import io.miragon.blueprint.application.port.inbound.RequestOrderCancellationUseCase
import io.miragon.blueprint.application.port.inbound.SendCancellationConfirmationUseCase
import io.miragon.blueprint.application.port.inbound.SendContractUseCase
import io.miragon.blueprint.application.port.inbound.SendSignatureReminderUseCase
import io.miragon.blueprint.application.port.outbound.LeasingProcess
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.bpmn.runtime.path.ProcessPath
import io.miragon.bpmn.runtime.path.enter
import io.miragon.bpmn.runtime.path.inside
import io.miragon.bpmn.runtime.path.interruptedBy
import io.miragon.bpmn.runtime.path.onto
import io.miragon.bpmn.runtime.path.then
import io.miragon.bpmn.runtime.path.throwingCompensation
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.verify
import org.assertj.core.api.Assertions
import org.finos.fluxnova.bpm.engine.HistoryService
import org.finos.fluxnova.bpm.engine.ProcessEngine
import org.finos.fluxnova.bpm.engine.RuntimeService
import org.finos.fluxnova.bpm.engine.runtime.ProcessInstance
import org.finos.fluxnova.bpm.engine.test.assertions.bpmn.BpmnAwareTests.assertThat
import org.finos.fluxnova.bpm.engine.test.assertions.bpmn.BpmnAwareTests.calledProcessInstance
import org.finos.fluxnova.bpm.engine.test.assertions.bpmn.BpmnAwareTests.execute
import org.finos.fluxnova.bpm.engine.test.assertions.bpmn.BpmnAwareTests.init
import org.finos.fluxnova.bpm.engine.test.assertions.bpmn.BpmnAwareTests.job
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import java.time.LocalDateTime

@SpringBootTest
@ActiveProfiles("test")
class BikeLeasingProcessTest {

    @Autowired
    private lateinit var process: LeasingProcess

    @Autowired
    private lateinit var runtimeService: RuntimeService

    @Autowired
    private lateinit var historyService: HistoryService

    @Autowired
    private lateinit var processEngine: ProcessEngine

    @MockkBean(relaxed = true)
    private lateinit var rejectApplicationUseCase: RejectApplicationUseCase

    @MockkBean(relaxed = true)
    private lateinit var sendContractUseCase: SendContractUseCase

    @MockkBean(relaxed = true)
    private lateinit var cancelContractUseCase: CancelContractUseCase

    @MockkBean(relaxed = true)
    private lateinit var issueInsurancePolicyUseCase: IssueInsurancePolicyUseCase

    @MockkBean(relaxed = true)
    private lateinit var cancelInsurancePolicyUseCase: CancelInsurancePolicyUseCase

    @MockkBean(relaxed = true)
    private lateinit var sendSignatureReminderUseCase: SendSignatureReminderUseCase

    @MockkBean(relaxed = true)
    private lateinit var sendCancellationConfirmationUseCase: SendCancellationConfirmationUseCase

    @MockkBean(relaxed = true)
    private lateinit var requestOrderCancellationUseCase: RequestOrderCancellationUseCase

    @MockkBean(relaxed = true)
    private lateinit var bookCancellationCostsUseCase: BookCancellationCostsUseCase

    @MockkBean(relaxed = true)
    private lateinit var orderBikeUseCase: OrderBikeUseCase

    @MockkBean(relaxed = true)
    private lateinit var activateLeasingUseCase: ActivateLeasingUseCase

    /** Every use case behind the process, so a scenario can confirm that no other one was called. */
    private val useCases: Array<Any>
        get() = arrayOf(
            rejectApplicationUseCase,
            sendContractUseCase,
            cancelContractUseCase,
            issueInsurancePolicyUseCase,
            cancelInsurancePolicyUseCase,
            sendSignatureReminderUseCase,
            sendCancellationConfirmationUseCase,
            requestOrderCancellationUseCase,
            bookCancellationCostsUseCase,
            orderBikeUseCase,
            activateLeasingUseCase,
        )

    @BeforeEach
    fun setUp() {
        init(processEngine)
        every { orderBikeUseCase.orderBike(any(), any()) } returns Response.Ordered(OrderId("ORDER-1"))
    }

    @Test
    fun `happy path - contract signed, bike available, leasing becomes active`() {
        // given
        val id = submit(age = 35, income = 3500.0)
        val instance = runtimeService.findProcessInstance(id)

        // when
        signContractAndIssuePolicy(id, instance)
        execute(job(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, instance))
        execute(job(FlowNodes.GatewayJoin.ELEMENT_ID, instance)) // -> handover wait state
        reportHandoverAndActivate(id, instance)

        // then
        assertThat(instance)
            .isEnded
            .hasPassedInOrder(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .onto { it.subProcessConcludeContract }
                    .inside {
                        enter { it.startEventCustomerEligible }
                            .then { it.serviceTaskSendContract }
                            .then { it.gatewayAwaitSignature }
                            .then { it.eventContractSigned }
                            .then { it.endEventContractValid }
                    }
                    .then { it.gatewayFork }
                    .then { it.serviceTaskIssueInsurancePolicy }
                    .then { it.gatewayJoin }
                    .then { it.eventHandoverReported }
                    .then { it.eventWithdrawalPeriodElapsed }
                    .then { it.endEventLeasingActive },
            )
            .hasPassedInOrder(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .onto { it.subProcessConcludeContract }
                    .inside {
                        enter { it.startEventCustomerEligible }
                            .then { it.serviceTaskSendContract }
                            .then { it.gatewayAwaitSignature }
                            .then { it.eventContractSigned }
                            .then { it.endEventContractValid }
                    }
                    .then { it.gatewayFork }
                    .then { it.gatewayBikeSourceJoin }
                    .then { it.serviceTaskOrderBike }
                    .then { it.gatewayJoin },
            )
            .hasNotPassed(
                FlowNodes.EventBikeUnavailable.ELEMENT_ID,
                FlowNodes.EndEventApplicationRejected.ELEMENT_ID,
                FlowNodes.EndEventApplicationCancelled.ELEMENT_ID,
                FlowNodes.EndEventContractCancelled.ELEMENT_ID,
            )

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id)
            issueInsurancePolicyUseCase.issuePolicy(id)
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            activateLeasingUseCase.activate(id)
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `escalation - contract not signed in time is escalated and rejected`() {
        // given
        val id = submit(age = 35, income = 3500.0)
        val instance = runtimeService.findProcessInstance(id)

        // when
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        processEngine.fireTimer(FlowNodes.EventSignatureDeadline) // deadline -> escalation -> rejection
        execute(job(FlowNodes.ServiceTaskSendRejection.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendRejection.ELEMENT_ID, instance))

        // then
        assertThat(instance)
            .isEnded
            .hasPassedInOrder(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .onto { it.subProcessConcludeContract }
                    .enter { it.startEventCustomerEligible }
                    .then { it.serviceTaskSendContract }
                    .then { it.gatewayAwaitSignature }
                    .then { it.eventSignatureDeadline }
                    .then { it.endEventNotSigned }
                    .interruptedBy(FlowNodes.SubProcessConcludeContract) { it.eventContractNotSigned }
                    .then { it.gatewayRejectionJoin }
                    .then { it.serviceTaskSendRejection }
                    .then { it.endEventApplicationRejected },
            )
            .hasNotPassed(FlowNodes.EndEventLeasingActive.ELEMENT_ID)

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id)
            rejectApplicationUseCase.reject(id)
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `not solvent - the DMN routes the application straight to rejection`() {
        // given
        // age below 18 cannot sign a leasing contract, so the DMN returns solvent = false
        val id = submit(age = 15, income = 3500.0)
        val instance = runtimeService.findProcessInstance(id)

        // when
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance)) // -> DMN -> not solvent -> rejection
        execute(job(FlowNodes.ServiceTaskSendRejection.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendRejection.ELEMENT_ID, instance))

        // then
        assertThat(instance)
            .isEnded
            .hasPassedInOrder(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .then { it.gatewayRejectionJoin }
                    .then { it.serviceTaskSendRejection }
                    .then { it.endEventApplicationRejected },
            )
            .hasNotPassed(FlowNodes.SubProcessConcludeContract.ELEMENT_ID)

        verify(exactly = 1) {
            rejectApplicationUseCase.reject(id)
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `reminder - an unsigned contract gets one reminder before the deadline rejects it`() {
        // given
        val id = submit(age = 35, income = 3500.0)
        val instance = runtimeService.findProcessInstance(id)

        // when
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        processEngine.fireTimer(FlowNodes.EventSignatureReminder)
        execute(job(FlowNodes.ServiceTaskSendReminderMail.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendReminderMail.ELEMENT_ID, instance))
        processEngine.fireTimer(FlowNodes.EventSignatureDeadline)
        execute(job(FlowNodes.ServiceTaskSendRejection.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendRejection.ELEMENT_ID, instance))

        // then
        assertThat(instance)
            .isEnded
            .hasPassedInOrder(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .onto { it.subProcessConcludeContract }
                    .interruptedBy(FlowNodes.SubProcessConcludeContract) { it.eventSignatureReminder }
                    .then { it.serviceTaskSendReminderMail }
                    .then { it.endEventProspectReminded },
            )
            .hasPassed(FlowNodes.EndEventApplicationRejected.ELEMENT_ID)

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id)
            sendSignatureReminderUseCase.sendSignatureReminder(id)
            rejectApplicationUseCase.reject(id)
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `abort - withdrawing the application compensates the completed steps`() {
        // given
        every { requestOrderCancellationUseCase.requestCancellation(any()) } returns false
        val id = submit(age = 35, income = 3500.0)
        val instance = runtimeService.findProcessInstance(id)

        // when
        signContractAndIssuePolicy(id, instance)
        execute(job(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, instance))
        execute(job(FlowNodes.GatewayJoin.ELEMENT_ID, instance)) // -> handover wait state
        process.correlateApplicationWithdrawn(id)
        execute(job(FlowNodes.StartEventApplicationWithdrawn.ELEMENT_ID, instance)) // -> compensation
        returnBikeAndBookCosts(id, instance)
        execute(job(FlowNodes.ServiceTaskSendCancellationConfirmation.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendCancellationConfirmation.ELEMENT_ID, instance))

        // then
        assertThat(instance)
            .isEnded
            .hasPassed(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .onto { it.subProcessConcludeContract }
                    .inside {
                        enter { it.startEventCustomerEligible }
                            .then { it.serviceTaskSendContract }
                            .then { it.gatewayAwaitSignature }
                            .then { it.eventContractSigned }
                            .then { it.endEventContractValid }
                    }
                    .then { it.gatewayFork }
                    .then { it.gatewayBikeSourceJoin }
                    .then { it.serviceTaskOrderBike }
                    .enter(FlowNodes.SubProcessApplicationWithdrawn) { it.startEventApplicationWithdrawn }
                    .then { it.eventReverseApplication }
                    .throwingCompensation(FlowNodes.EventCompensateContract) { it.serviceTaskCancelContract }
                    .throwingCompensation(FlowNodes.EventCompensateInsurance) { it.serviceTaskCancelPolicy }
                    .throwingCompensation(FlowNodes.EventCompensateOrder) { it.callActivityCancelBikeOrder }
                    .then { it.serviceTaskSendCancellationConfirmation }
                    .then { it.endEventApplicationCancelled },
            )
            .hasNotPassed(FlowNodes.EndEventLeasingActive.ELEMENT_ID)

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id)
            issueInsurancePolicyUseCase.issuePolicy(id)
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            cancelInsurancePolicyUseCase.cancelPolicy(id)
            cancelContractUseCase.cancelContract(id)
            requestOrderCancellationUseCase.requestCancellation(OrderId("ORDER-1"))
            bookCancellationCostsUseCase.bookCosts(OrderId("ORDER-1"))
            sendCancellationConfirmationUseCase.sendCancellationConfirmation(id)
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `bike unavailable - clarifying an alternative re-orders and leasing becomes active`() {
        // given
        // the first order finds the requested bike unavailable, the re-order after the alternative succeeds
        every { orderBikeUseCase.orderBike(any(), any()) } returns
            Response.Unavailable andThen Response.Ordered(OrderId("ORDER-2"))
        val id = submit(age = 35, income = 3500.0)
        val instance = runtimeService.findProcessInstance(id)

        // when
        signContractAndIssuePolicy(id, instance)
        execute(job(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, instance)) // unavailable -> parks on the clarify-alternative user task
        // the alternative is clarified from the outside — the "external" completion of the user task
        process.completeAlternativeClarification(id, alternativeFound = true, bikeId = BikeId("BIKE-ALT"))
        execute(job(FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, instance)) // re-order succeeds
        execute(job(FlowNodes.GatewayJoin.ELEMENT_ID, instance)) // -> handover wait state
        reportHandoverAndActivate(id, instance)

        // then
        assertThat(instance)
            .isEnded
            .hasPassedInOrder(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .onto { it.subProcessConcludeContract }
                    .inside {
                        enter { it.startEventCustomerEligible }
                            .then { it.serviceTaskSendContract }
                            .then { it.gatewayAwaitSignature }
                            .then { it.eventContractSigned }
                            .then { it.endEventContractValid }
                    }
                    .then { it.gatewayFork }
                    .then { it.gatewayBikeSourceJoin }
                    .then { it.serviceTaskOrderBike }
                    .interruptedBy(FlowNodes.ServiceTaskOrderBike) { it.eventBikeUnavailable }
                    .then { it.userTaskClarifyAlternative }
                    .then { it.gatewayAlternativeFound }
                    .then { it.gatewayBikeSourceJoin }
                    .then { it.serviceTaskOrderBike }
                    .then { it.gatewayJoin }
                    .then { it.eventHandoverReported }
                    .then { it.eventWithdrawalPeriodElapsed }
                    .then { it.endEventLeasingActive },
            )
            .hasNotPassed(
                FlowNodes.EndEventContractCancelled.ELEMENT_ID,
                FlowNodes.EndEventApplicationRejected.ELEMENT_ID,
            )

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id)
            issueInsurancePolicyUseCase.issuePolicy(id)
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            orderBikeUseCase.orderBike(id, BikeId("BIKE-ALT"))
            activateLeasingUseCase.activate(id)
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `bike unavailable - declining the alternative reverses contract and policy without cancelling an order`() {
        // given
        val id = submitUntilBikeUnavailable()
        val instance = runtimeService.findProcessInstance(id)

        // when
        process.completeAlternativeClarification(id, alternativeFound = false)
        execute(job(FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID, instance)) // -> compensation
        execute(job(FlowNodes.ServiceTaskConfirmContractCancellation.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskConfirmContractCancellation.ELEMENT_ID, instance)) // -> end cancelled

        // then
        assertThat(instance)
            .isEnded
            .hasPassed(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .onto { it.subProcessConcludeContract }
                    .inside {
                        enter { it.startEventCustomerEligible }
                            .then { it.serviceTaskSendContract }
                            .then { it.gatewayAwaitSignature }
                            .then { it.eventContractSigned }
                            .then { it.endEventContractValid }
                    }
                    .then { it.gatewayFork }
                    .then { it.gatewayBikeSourceJoin }
                    .then { it.serviceTaskOrderBike }
                    .interruptedBy(FlowNodes.ServiceTaskOrderBike) { it.eventBikeUnavailable }
                    .then { it.userTaskClarifyAlternative }
                    .then { it.gatewayAlternativeFound }
                    .then { it.eventTriggerReversal }
                    .throwingCompensation(FlowNodes.EventCompensateContract) { it.serviceTaskCancelContract }
                    .throwingCompensation(FlowNodes.EventCompensateInsurance) { it.serviceTaskCancelPolicy }
                    .then { it.serviceTaskConfirmContractCancellation }
                    .then { it.endEventContractCancelled },
            )
            .hasNotPassed(
                FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID,
                FlowNodes.EndEventLeasingActive.ELEMENT_ID,
            )

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id)
            issueInsurancePolicyUseCase.issuePolicy(id)
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            cancelInsurancePolicyUseCase.cancelPolicy(id)
            cancelContractUseCase.cancelContract(id)
            sendCancellationConfirmationUseCase.sendCancellationConfirmation(id)
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `abort while clarifying an alternative - compensates contract and policy without cancelling an order`() {
        // given
        val id = submitUntilBikeUnavailable()
        val instance = runtimeService.findProcessInstance(id)

        // when
        process.correlateApplicationWithdrawn(id)
        execute(job(FlowNodes.StartEventApplicationWithdrawn.ELEMENT_ID, instance)) // -> compensation
        execute(job(FlowNodes.ServiceTaskSendCancellationConfirmation.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendCancellationConfirmation.ELEMENT_ID, instance)) // -> end cancelled

        // then
        assertThat(instance)
            .isEnded
            .hasPassed(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .onto { it.subProcessConcludeContract }
                    .inside {
                        enter { it.startEventCustomerEligible }
                            .then { it.serviceTaskSendContract }
                            .then { it.gatewayAwaitSignature }
                            .then { it.eventContractSigned }
                            .then { it.endEventContractValid }
                    }
                    .then { it.gatewayFork }
                    .then { it.gatewayBikeSourceJoin }
                    .then { it.serviceTaskOrderBike }
                    .interruptedBy(FlowNodes.ServiceTaskOrderBike) { it.eventBikeUnavailable }
                    .then { it.userTaskClarifyAlternative }
                    .enter(FlowNodes.SubProcessApplicationWithdrawn) { it.startEventApplicationWithdrawn }
                    .then { it.eventReverseApplication }
                    .throwingCompensation(FlowNodes.EventCompensateContract) { it.serviceTaskCancelContract }
                    .throwingCompensation(FlowNodes.EventCompensateInsurance) { it.serviceTaskCancelPolicy }
                    .then { it.serviceTaskSendCancellationConfirmation }
                    .then { it.endEventApplicationCancelled },
            )
            .hasNotPassed(FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID)

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id)
            issueInsurancePolicyUseCase.issuePolicy(id)
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            cancelInsurancePolicyUseCase.cancelPolicy(id)
            cancelContractUseCase.cancelContract(id)
            sendCancellationConfirmationUseCase.sendCancellationConfirmation(id)
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `abort after an accepted alternative - cancels the one placed order exactly once`() {
        // given
        every { requestOrderCancellationUseCase.requestCancellation(any()) } returns true
        val id = submitUntilBikeUnavailable()
        val instance = runtimeService.findProcessInstance(id)

        // when
        process.completeAlternativeClarification(id, alternativeFound = true, bikeId = BikeId("BIKE-ALT"))
        execute(job(FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, instance)) // re-order succeeds
        execute(job(FlowNodes.GatewayJoin.ELEMENT_ID, instance)) // -> handover wait state
        process.correlateApplicationWithdrawn(id)
        execute(job(FlowNodes.StartEventApplicationWithdrawn.ELEMENT_ID, instance)) // -> compensation
        execute(job(CancelBikeOrderProcessApi.FlowNodes.StartEventCancellationRequired.ELEMENT_ID, calledProcessInstance(instance)))
        execute(job(CancelBikeOrderProcessApi.FlowNodes.ServiceTaskRequestCancellation.ELEMENT_ID, calledProcessInstance(instance)))
        execute(job(CancelBikeOrderProcessApi.FlowNodes.ServiceTaskRequestCancellation.ELEMENT_ID, calledProcessInstance(instance))) // the dealer cancels the order
        execute(job(CancelBikeOrderProcessApi.FlowNodes.GatewayJoin.ELEMENT_ID, calledProcessInstance(instance))) // -> order reversed without a return to clarify
        execute(job(FlowNodes.ServiceTaskSendCancellationConfirmation.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendCancellationConfirmation.ELEMENT_ID, instance))

        // then
        assertThat(instance).isEnded.hasPassed(FlowNodes.EndEventApplicationCancelled.ELEMENT_ID)
        val orderCancellations =
            historyService
                .createHistoricProcessInstanceQuery()
                .processDefinitionKey(CancelBikeOrderProcessApi.PROCESS_ID.value)
                .superProcessInstanceId(instance.id)
                .count()
        Assertions.assertThat(orderCancellations).isEqualTo(1)

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id)
            issueInsurancePolicyUseCase.issuePolicy(id)
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            orderBikeUseCase.orderBike(id, BikeId("BIKE-ALT"))
            cancelInsurancePolicyUseCase.cancelPolicy(id)
            cancelContractUseCase.cancelContract(id)
            requestOrderCancellationUseCase.requestCancellation(OrderId("ORDER-2"))
            sendCancellationConfirmationUseCase.sendCancellationConfirmation(id)
        }
        confirmVerified(*useCases)
    }

    /** Drives a submitted application through the signed contract and the issued insurance policy. */
    private fun signContractAndIssuePolicy(id: ApplicationId, instance: ProcessInstance) {
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.StartEventLeasingRequestReceived.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskSendContract.ELEMENT_ID, instance))
        process.correlateContractSigned(id)
        execute(job(FlowNodes.EventContractSigned.ELEMENT_ID, instance)) // forks into insurance + bike order
        execute(job(FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID, instance))
        execute(job(FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID, instance))
        execute(job(FlowNodes.GatewayJoin.ELEMENT_ID, instance))
    }

    /** Drives an ordered bike from its handover through the withdrawal period: the leasing becomes active. */
    private fun reportHandoverAndActivate(id: ApplicationId, instance: ProcessInstance) {
        process.correlateHandoverReported(id)
        execute(job(FlowNodes.EventHandoverReported.ELEMENT_ID, instance)) // -> withdrawal-period timer
        processEngine.fireTimer(FlowNodes.EventWithdrawalPeriodElapsed)
        execute(job(FlowNodes.EndEventLeasingActive.ELEMENT_ID, instance))
    }

    /** Drives the order cancellation the dealer refuses: the customer returns the bike and the costs are booked. */
    private fun returnBikeAndBookCosts(id: ApplicationId, instance: ProcessInstance) {
        execute(job(CancelBikeOrderProcessApi.FlowNodes.StartEventCancellationRequired.ELEMENT_ID, calledProcessInstance(instance)))
        execute(job(CancelBikeOrderProcessApi.FlowNodes.ServiceTaskRequestCancellation.ELEMENT_ID, calledProcessInstance(instance)))
        execute(job(CancelBikeOrderProcessApi.FlowNodes.ServiceTaskRequestCancellation.ELEMENT_ID, calledProcessInstance(instance)))
        process.completeReturnClarification(id)
        execute(job(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID, calledProcessInstance(instance)))
        execute(job(CancelBikeOrderProcessApi.FlowNodes.ServiceTaskBookCosts.ELEMENT_ID, calledProcessInstance(instance)))
        execute(job(CancelBikeOrderProcessApi.FlowNodes.ServiceTaskBookCosts.ELEMENT_ID, calledProcessInstance(instance)))
        execute(job(CancelBikeOrderProcessApi.FlowNodes.GatewayJoin.ELEMENT_ID, calledProcessInstance(instance)))
    }

    /** Drives a signed, insured application to the clarify-alternative task: the dealer has no bike. */
    private fun submitUntilBikeUnavailable(): ApplicationId {
        every { orderBikeUseCase.orderBike(any(), any()) } returns
            Response.Unavailable andThen Response.Ordered(OrderId("ORDER-2"))

        val id = submit(age = 35, income = 3500.0)
        val instance = runtimeService.findProcessInstance(id)
        signContractAndIssuePolicy(id, instance)
        execute(job(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, instance)) // unavailable -> parks on the clarify-alternative user task
        return id
    }

    private fun submit(age: Int, income: Double, bikeId: String = "BIKE-TEST"): ApplicationId {
        val application =
            LeasingApplication(
                id = ApplicationId.new(),
                customerName = CustomerName("Test Customer"),
                email = Email("test@example.com"),
                age = age,
                monthlyNetIncome = income,
                bikeId = BikeId(bikeId),
                status = LeasingStatus.RECEIVED,
                createdAt = LocalDateTime.now(),
            )
        process.submitRequest(application)
        return application.id
    }
}
