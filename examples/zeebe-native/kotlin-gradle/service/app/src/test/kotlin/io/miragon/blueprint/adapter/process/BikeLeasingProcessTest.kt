package io.miragon.blueprint.adapter.process

import com.ninjasquad.springmockk.MockkBean
import io.camunda.client.CamundaClient
import io.camunda.process.test.api.CamundaAssert
import io.camunda.process.test.api.CamundaProcessTestContext
import io.camunda.process.test.api.CamundaSpringProcessTest
import io.camunda.process.test.api.assertions.ProcessInstanceSelectors
import io.miragon.blueprint.adapter.outbound.zeebe.TaskInboxAdapter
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
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.miragon.blueprint.domain.leasing.LeasingApplication
import io.miragon.blueprint.domain.leasing.LeasingStatus
import io.miragon.bpmn.runtime.path.ProcessPath
import io.miragon.bpmn.runtime.path.enter
import io.miragon.bpmn.runtime.path.inside
import io.miragon.bpmn.runtime.path.interruptedBy
import io.miragon.bpmn.runtime.path.onto
import io.miragon.bpmn.runtime.path.then
import io.miragon.bpmn.runtime.path.throwingCompensation
import io.miragon.common.test.assertions.hasCompletedElements
import io.miragon.common.test.assertions.hasCompletedElementsInOrder
import io.miragon.common.test.config.TestProcessEngineConfiguration
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.LocalDateTime

/**
 * Process test for the MiraVelo Bike-Leasing process on a real (in-container) Camunda 8 engine.
 * `@CamundaSpringProcessTest` starts the engine, the workers auto-register from their `@JobWorker`
 * annotations, and the use cases are mocked so we assert the *process* behaviour. Because Zeebe drives
 * itself asynchronously, `CamundaAssert` (which polls until a timeout) doubles as the synchronisation
 * mechanism: asserting a wait-state element has completed is how we wait for it. Timers are advanced
 * with `processTestContext.increaseTime`, messages are published through the real process adapter, and
 * user tasks are completed through the test context.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@CamundaSpringProcessTest
@ActiveProfiles("test")
@Import(TestProcessEngineConfiguration::class)
class BikeLeasingProcessTest {

    @Autowired
    private lateinit var camundaClient: CamundaClient

    @Autowired
    private lateinit var processTestContext: CamundaProcessTestContext

    @Autowired
    private lateinit var process: LeasingProcess

    @Autowired
    private lateinit var transactions: TransactionTemplate

    @Autowired
    private lateinit var inbox: TaskInboxAdapter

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
        every { orderBikeUseCase.orderBike(any(), any()) } returns Response.Ordered(OrderId("ORDER-1"))
    }

    @Test
    fun `happy path - contract signed, bike available, leasing becomes active`() {
        val id = submit(age = 35, income = 3500.0)
        val instanceKey = awaitProcessInstance()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)

        // wait until the contract was sent and the process parks on the await-signature gateway
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract)
        inTransaction { process.correlateContractSigned(id) }

        // the fork runs insurance + bike order, then joins and parks on the handover message
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(FlowNodes.ServiceTaskIssueInsurancePolicy, FlowNodes.ServiceTaskOrderBike)
        inTransaction { process.correlateHandoverReported(id) }

        // the 14-day withdrawal period elapses
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.EventHandoverReported)
        processTestContext.increaseTime(Duration.ofDays(14).plusHours(1))

        CamundaAssert.assertThatProcessInstance(instance).isCompleted()
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElementsInOrder(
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
                    .then { it.serviceTaskActivateLeasing }
                    .then { it.endEventLeasingActive },
            )
            .hasCompletedElementsInOrder(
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
            .hasNotActivatedElements(FlowNodes.EventBikeUnavailable.ELEMENT_ID)

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id, any())
            issueInsurancePolicyUseCase.issuePolicy(id, any())
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            activateLeasingUseCase.activate(id, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `escalation - contract not signed in time is escalated and rejected`() {
        val id = submit(age = 35, income = 3500.0)
        val instanceKey = awaitProcessInstance()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)

        // park on the await-signature gateway, then let the 14-day signature deadline elapse
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract)
        processTestContext.increaseTime(Duration.ofDays(14).plusHours(1))

        CamundaAssert.assertThatProcessInstance(instance).isCompleted()
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElementsInOrder(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .onto { it.subProcessConcludeContract }
                    .inside {
                        enter { it.startEventCustomerEligible }
                            .then { it.serviceTaskSendContract }
                            .then { it.gatewayAwaitSignature }
                            .then { it.eventSignatureDeadline }
                    }
                    .interruptedBy(FlowNodes.SubProcessConcludeContract) { it.eventContractNotSigned }
                    .then { it.gatewayRejectionJoin }
                    .then { it.serviceTaskSendRejection }
                    .then { it.endEventApplicationRejected },
            )
            .hasTerminatedElements(FlowNodes.EndEventNotSigned.ELEMENT_ID)

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id, any())
            rejectApplicationUseCase.reject(id, any())
        }
        // the 14-day jump also passes the 7-day reminder: its mail goes out unless the deadline interrupts it first
        verify(atMost = 1) { sendSignatureReminderUseCase.sendSignatureReminder(id, any()) }
        confirmVerified(*useCases)
    }

    @Test
    fun `not solvent - the DMN routes the application straight to rejection`() {
        // age below 18 cannot sign a leasing contract, so the DMN returns solvent = false
        val id = submit(age = 15, income = 3500.0)
        val instanceKey = awaitProcessInstance()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)

        CamundaAssert.assertThatProcessInstance(instance).isCompleted()
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElementsInOrder(
            ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                .then { it.businessRuleTaskCheckCreditRating }
                .then { it.gatewayIsSolvent }
                .then { it.gatewayRejectionJoin }
                .then { it.serviceTaskSendRejection }
                .then { it.endEventApplicationRejected },
        )

        verify(exactly = 1) {
            rejectApplicationUseCase.reject(id, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `reminder - an unsigned contract gets one reminder before the deadline rejects it`() {
        val id = submit(age = 35, income = 3500.0)
        val instanceKey = awaitProcessInstance()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)

        // park on the await-signature gateway, then let the 7-day reminder elapse
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract)
        processTestContext.increaseTime(Duration.ofDays(7).plusHours(1))
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(FlowNodes.ServiceTaskSendReminderMail, FlowNodes.EndEventProspectReminded)
            .hasActiveElements(FlowNodes.GatewayAwaitSignature.ELEMENT_ID)

        // the 14-day signature deadline elapses as well
        processTestContext.increaseTime(Duration.ofDays(7))

        CamundaAssert.assertThatProcessInstance(instance).isCompleted()
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElementsInOrder(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .onto { it.subProcessConcludeContract }
                    .interruptedBy(FlowNodes.SubProcessConcludeContract) { it.eventSignatureReminder }
                    .then { it.serviceTaskSendReminderMail }
                    .then { it.endEventProspectReminded },
            )
            .hasCompletedElements(FlowNodes.EndEventApplicationRejected)

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id, any())
            sendSignatureReminderUseCase.sendSignatureReminder(id, any())
            rejectApplicationUseCase.reject(id, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `abort - withdrawing the application compensates the completed steps`() {
        every { requestOrderCancellationUseCase.requestCancellation(any()) } returns false

        val id = submit(age = 35, income = 3500.0)
        val instanceKey = awaitProcessInstance()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)

        // drive to the handover wait state (contract signed, bike ordered, insured)
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract)
        inTransaction { process.correlateContractSigned(id) }
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(FlowNodes.ServiceTaskIssueInsurancePolicy, FlowNodes.ServiceTaskOrderBike)

        // withdraw -> compensation. The cancelBikeOrder call activity runs in its own (child)
        // process instance and parks on its clarify-return task, so we look it up by element id only.
        inTransaction { process.correlateApplicationWithdrawn(id) }
        awaitUserTaskCreated(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID)
        inTransaction { process.completeReturnClarification(id) }

        CamundaAssert.assertThatProcessInstance(instance).isCompleted()
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(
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
                .then { it.gatewayJoin }
                .enter(FlowNodes.SubProcessApplicationWithdrawn) { it.startEventApplicationWithdrawn }
                .then { it.eventReverseApplication }
                .throwingCompensation(FlowNodes.EventCompensateContract) { it.serviceTaskCancelContract }
                .throwingCompensation(FlowNodes.EventCompensateInsurance) { it.serviceTaskCancelPolicy }
                .throwingCompensation(FlowNodes.EventCompensateOrder) { it.callActivityCancelBikeOrder }
                .then { it.serviceTaskSendCancellationConfirmation }
                .then { it.endEventApplicationCancelled },
        )

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id, any())
            issueInsurancePolicyUseCase.issuePolicy(id, any())
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            cancelInsurancePolicyUseCase.cancelPolicy(id, any())
            cancelContractUseCase.cancelContract(id, any())
            requestOrderCancellationUseCase.requestCancellation(OrderId("ORDER-1"))
            bookCancellationCostsUseCase.bookCosts(OrderId("ORDER-1"), any())
            sendCancellationConfirmationUseCase.sendCancellationConfirmation(id, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `bike unavailable - clarifying an alternative re-orders and leasing becomes active`() {
        // the first order finds nothing -> parks on the clarify-alternative user task
        val (id, instanceKey) = submitUntilBikeUnavailable()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)
        acceptAlternative()
        CamundaAssert.assertThatProcessInstance(instance).hasVariable(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.value, "BIKE-ALT")

        // re-order succeeds -> join -> handover -> withdrawal period
        inTransaction { process.correlateHandoverReported(id) }
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.EventHandoverReported)
        processTestContext.increaseTime(Duration.ofDays(14).plusHours(1))

        // the first order is left through the error boundary event, so it is terminated, not completed
        CamundaAssert.assertThatProcessInstance(instance).isCompleted()
        CamundaAssert.assertThatProcessInstance(instance)
            .hasTerminatedElement(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, 1)
            .hasCompletedElement(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, 1)
            .hasCompletedElementsInOrder(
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
                    .interruptedBy(FlowNodes.ServiceTaskOrderBike) { it.eventBikeUnavailable }
                    .then { it.userTaskClarifyAlternative }
                    .then { it.gatewayAlternativeFound }
                    .then { it.gatewayBikeSourceJoin }
                    .then { it.serviceTaskOrderBike }
                    .then { it.gatewayJoin }
                    .then { it.eventHandoverReported }
                    .then { it.eventWithdrawalPeriodElapsed }
                    .then { it.serviceTaskActivateLeasing }
                    .then { it.endEventLeasingActive },
            )

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id, any())
            issueInsurancePolicyUseCase.issuePolicy(id, any())
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            orderBikeUseCase.orderBike(id, BikeId("BIKE-ALT"))
            activateLeasingUseCase.activate(id, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `bike unavailable - declining the alternative reverses contract and policy without cancelling an order`() {
        val (id, instanceKey) = submitUntilBikeUnavailable()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)

        processTestContext.completeUserTask(
            FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID,
            mapOf(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.value to false),
        )

        // compensation -> cancellation confirmation -> end cancelled; the failed order registered no compensation
        CamundaAssert.assertThatProcessInstance(instance).isCompleted()
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(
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
                    .interruptedBy(FlowNodes.ServiceTaskOrderBike) { it.eventBikeUnavailable }
                    .then { it.userTaskClarifyAlternative }
                    .then { it.gatewayAlternativeFound }
                    .then { it.eventTriggerReversal }
                    .throwingCompensation(FlowNodes.EventCompensateContract) { it.serviceTaskCancelContract }
                    .throwingCompensation(FlowNodes.EventCompensateInsurance) { it.serviceTaskCancelPolicy }
                    .then { it.serviceTaskConfirmContractCancellation }
                    .then { it.endEventContractCancelled },
            )
            .hasNotActivatedElements(
                FlowNodes.EventCompensateOrder.ELEMENT_ID,
                FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID,
                FlowNodes.EndEventLeasingActive.ELEMENT_ID,
            )
        assertThat(orderCancellationsOf(instanceKey)).isZero()

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id, any())
            issueInsurancePolicyUseCase.issuePolicy(id, any())
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            cancelInsurancePolicyUseCase.cancelPolicy(id, any())
            cancelContractUseCase.cancelContract(id, any())
            sendCancellationConfirmationUseCase.sendCancellationConfirmation(id, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `abort while clarifying an alternative - compensates contract and policy without cancelling an order`() {
        val (id, instanceKey) = submitUntilBikeUnavailable()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)

        inTransaction { process.correlateApplicationWithdrawn(id) }

        CamundaAssert.assertThatProcessInstance(instance).isCompleted()
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(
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
                    .interruptedBy(FlowNodes.ServiceTaskOrderBike) { it.eventBikeUnavailable }
                    .enter(FlowNodes.SubProcessApplicationWithdrawn) { it.startEventApplicationWithdrawn }
                    .then { it.eventReverseApplication }
                    .throwingCompensation(FlowNodes.EventCompensateContract) { it.serviceTaskCancelContract }
                    .throwingCompensation(FlowNodes.EventCompensateInsurance) { it.serviceTaskCancelPolicy }
                    .then { it.serviceTaskSendCancellationConfirmation }
                    .then { it.endEventApplicationCancelled },
            )
            .hasNotActivatedElements(
                FlowNodes.EventCompensateOrder.ELEMENT_ID,
                FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID,
            )
        assertThat(orderCancellationsOf(instanceKey)).isZero()

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id, any())
            issueInsurancePolicyUseCase.issuePolicy(id, any())
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            cancelInsurancePolicyUseCase.cancelPolicy(id, any())
            cancelContractUseCase.cancelContract(id, any())
            sendCancellationConfirmationUseCase.sendCancellationConfirmation(id, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `abort after an accepted alternative - cancels the one placed order exactly once`() {
        every { requestOrderCancellationUseCase.requestCancellation(any()) } returns true

        val (id, instanceKey) = submitUntilBikeUnavailable()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)

        // the re-order succeeds -> handover wait state
        acceptAlternative()
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskOrderBike)

        // the dealer cancels the order -> order reversed without a return to clarify
        inTransaction { process.correlateApplicationWithdrawn(id) }

        CamundaAssert.assertThatProcessInstance(instance).isCompleted()
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(FlowNodes.EndEventApplicationCancelled)
            .hasCompletedElement(FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID, 1)
        CamundaAssert.assertThatProcessInstance(ProcessInstanceSelectors.byParentProcessInstanceKey(instanceKey))
            .hasCompletedElements(CancelBikeOrderProcessApi.FlowNodes.EndEventOrderReversed.ELEMENT_ID)
            .hasNotActivatedElements(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID)
        assertThat(orderCancellationsOf(instanceKey)).isEqualTo(1)

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id, any())
            issueInsurancePolicyUseCase.issuePolicy(id, any())
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            orderBikeUseCase.orderBike(id, BikeId("BIKE-ALT"))
            cancelInsurancePolicyUseCase.cancelPolicy(id, any())
            cancelContractUseCase.cancelContract(id, any())
            requestOrderCancellationUseCase.requestCancellation(OrderId("ORDER-2"))
            sendCancellationConfirmationUseCase.sendCancellationConfirmation(id, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `bike unavailable - the inbox lists the case and the process adapter completes its task`() {
        val (id, instanceKey) = submitUntilBikeUnavailable()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)

        // the open clarification task shows up in the inbox
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted { assertThat(inbox.findOpenClarifications().map { it.applicationId }).contains(id) }

        inTransaction {
            process.completeAlternativeClarification(id, alternativeFound = true, bikeId = BikeId("BIKE-ALT"))
        }

        CamundaAssert.assertThatProcessInstance(instance)
            .hasVariable(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.value, "BIKE-ALT")
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElement(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, 1)

        // and the task is completed, so the case disappears from the inbox
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted { assertThat(inbox.findOpenClarifications().map { it.applicationId }).doesNotContain(id) }

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id, any())
            issueInsurancePolicyUseCase.issuePolicy(id, any())
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
            orderBikeUseCase.orderBike(id, BikeId("BIKE-ALT"))
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `dealer outage - the order counts down its retries and raises an incident`() {
        every { orderBikeUseCase.orderBike(any(), any()) } throws IllegalStateException("dealer down")

        val id = submit(age = 35, income = 3500.0)
        val instanceKey = awaitProcessInstance()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)

        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract)
        inTransaction { process.correlateContractSigned(id) }

        // the worker fails the job with a 10s backoff per retry, so the incident takes about 20s
        Awaitility.await()
            .atMost(Duration.ofSeconds(60))
            .pollInSameThread()
            .pollInterval(Duration.ofSeconds(1))
            .untilAsserted { CamundaAssert.assertThatProcessInstance(instance).hasActiveIncidents() }

        verify(exactly = 1) {
            sendContractUseCase.sendContract(id, any())
            issueInsurancePolicyUseCase.issuePolicy(id, any())
        }
        verify(exactly = 3) {
            orderBikeUseCase.orderBike(id, BikeId("BIKE-TEST"))
        }
        confirmVerified(*useCases)
    }

    /** Drives a signed, insured application to the clarify-alternative task: the dealer has no bike. */
    private fun submitUntilBikeUnavailable(): Pair<ApplicationId, Long> {
        every { orderBikeUseCase.orderBike(any(), any()) } returns
            Response.Unavailable andThen Response.Ordered(OrderId("ORDER-2"))

        val id = submit(age = 35, income = 3500.0)
        val instanceKey = awaitProcessInstance()
        val instance = ProcessInstanceSelectors.byKey(instanceKey)

        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract)
        inTransaction { process.correlateContractSigned(id) }
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(FlowNodes.ServiceTaskIssueInsurancePolicy, FlowNodes.EventBikeUnavailable)
        awaitUserTaskCreated(FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID, instanceKey)
        return id to instanceKey
    }

    private fun acceptAlternative() =
        processTestContext.completeUserTask(
            FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID,
            mapOf(
                FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.value to true,
                FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.value to "BIKE-ALT",
            ),
        )

    private fun orderCancellationsOf(processInstanceKey: Long): Int =
        camundaClient.newProcessInstanceSearchRequest()
            .filter {
                it.processDefinitionId(CancelBikeOrderProcessApi.PROCESS_ID.value)
                it.parentProcessInstanceKey(processInstanceKey)
            }
            .send()
            .join()
            .items()
            .size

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
        inTransaction { process.submitRequest(application) }
        return application.id
    }

    private fun awaitProcessInstance(): Long {
        var instanceKey = 0L
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted {
                val instances = camundaClient.newProcessInstanceSearchRequest()
                    .filter { it.processDefinitionId(BikeLeasingProcessProcessApi.PROCESS_ID.value) }
                    .send()
                    .join()
                    .items()
                assert(instances.isNotEmpty()) { "no bike-leasing process instance was started" }
                instanceKey = instances.first().processInstanceKey
            }
        return instanceKey
    }

    private fun awaitUserTaskCreated(elementId: String, processInstanceKey: Long? = null) {
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted {
                val tasks = camundaClient.newUserTaskSearchRequest()
                    .filter {
                        it.elementId(elementId)
                        if (processInstanceKey != null) it.processInstanceKey(processInstanceKey)
                    }
                    .send()
                    .join()
                    .items()
                assert(tasks.isNotEmpty()) { "user task '$elementId' was not created" }
            }
    }

    /** The adapter stores its commands in the outbox, which needs a transaction; they reach Zeebe after the commit. */
    private fun inTransaction(command: () -> Unit) = transactions.executeWithoutResult { command() }

}
