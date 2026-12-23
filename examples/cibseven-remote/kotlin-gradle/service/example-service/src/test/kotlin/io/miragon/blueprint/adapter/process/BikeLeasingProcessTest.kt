package io.miragon.blueprint.adapter.process

import io.miragon.blueprint.adapter.inbound.cibseven.ActivateLeasingWorker
import io.miragon.blueprint.adapter.inbound.cibseven.BookCostsWorker
import io.miragon.blueprint.adapter.inbound.cibseven.CancelContractWorker
import io.miragon.blueprint.adapter.inbound.cibseven.CancelPolicyWorker
import io.miragon.blueprint.adapter.inbound.cibseven.IssueInsurancePolicyWorker
import io.miragon.blueprint.adapter.inbound.cibseven.OrderBikeWorker
import io.miragon.blueprint.adapter.inbound.cibseven.RequestCancellationWorker
import io.miragon.blueprint.adapter.inbound.cibseven.SendCancellationConfirmationWorker
import io.miragon.blueprint.adapter.inbound.cibseven.SendContractWorker
import io.miragon.blueprint.adapter.inbound.cibseven.SendRejectionWorker
import io.miragon.blueprint.adapter.inbound.cibseven.SendReminderMailWorker
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.application.port.inbound.ActivateLeasingUseCase
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase
import io.miragon.blueprint.application.port.inbound.CancelContractUseCase
import io.miragon.blueprint.application.port.inbound.CancelInsurancePolicyUseCase
import io.miragon.blueprint.application.port.inbound.IssueInsurancePolicyUseCase
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase
import io.miragon.blueprint.application.port.inbound.RejectApplicationUseCase
import io.miragon.blueprint.application.port.inbound.RequestOrderCancellationUseCase
import io.miragon.blueprint.application.port.inbound.SendCancellationConfirmationUseCase
import io.miragon.blueprint.application.port.inbound.SendContractUseCase
import io.miragon.blueprint.application.port.inbound.SendSignatureReminderUseCase
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.miragon.bpmn.runtime.path.ProcessPath
import io.miragon.bpmn.runtime.path.enter
import io.miragon.bpmn.runtime.path.inside
import io.miragon.bpmn.runtime.path.interruptedBy
import io.miragon.bpmn.runtime.path.onto
import io.miragon.bpmn.runtime.path.then
import io.miragon.bpmn.runtime.path.throwingCompensation
import org.assertj.core.api.Assertions
import org.cibseven.bpm.engine.ProcessEngine
import org.cibseven.bpm.engine.delegate.ExecutionListener
import org.cibseven.bpm.engine.delegate.TaskListener
import org.cibseven.bpm.engine.externaltask.ExternalTask
import org.cibseven.bpm.engine.test.Deployment
import org.cibseven.bpm.engine.test.assertions.bpmn.BpmnAwareTests.assertThat
import org.cibseven.bpm.engine.test.assertions.bpmn.BpmnAwareTests.calledProcessInstance
import org.cibseven.bpm.engine.test.assertions.bpmn.BpmnAwareTests.init
import org.cibseven.bpm.engine.test.mock.MockExpressionManager
import org.cibseven.bpm.engine.test.mock.Mocks
import org.cibseven.community.process_test_coverage.engine.platform7.ProcessCoverageInMemProcessEngineConfiguration
import org.cibseven.community.process_test_coverage.junit5.platform7.ProcessEngineCoverageExtension
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.util.UUID

/**
 * Process-model behaviour test for the `bike-leasing` model — it lives with the **process owner**
 * (this service), which also owns and deploys the model. Because the worker embeds no engine, the test
 * runs a **standalone in-memory engine** that records process test coverage, and deploys the model
 * from this service's own resources for each test.
 *
 * The service tasks are **external tasks**, and this service's **real workers** handle them: the test
 * hands each waiting task by topic to its worker via [ExternalTaskWorkers.handle], without the HTTP
 * transport, and mocks only the use cases behind the workers. User tasks, messages and timers are
 * released explicitly through [BikeLeasingProcessDriver]; after each step the process follows its async
 * continuations until it waits again, as the job executor does in production ([TestJobExecutor]), so a
 * scenario lists only what happens from outside. It therefore verifies the topology (routing, gateways, compensation, the event sub-process,
 * the DMN and the timers) together with the glue code: the variables each worker reads, the output
 * it returns and the BPMN error it raises.
 */
@Deployment(resources = ["bpmn/bike-leasing.bpmn", "bpmn/cancel-bike-order.bpmn", "dmn/check-credit-rating.dmn"])
class BikeLeasingProcessTest {

    private lateinit var engine: ProcessEngine

    private lateinit var driver: BikeLeasingProcessDriver

    private lateinit var workers: ExternalTaskWorkers

    private val sendContract = mockk<SendContractUseCase>(relaxed = true)
    private val sendReminder = mockk<SendSignatureReminderUseCase>(relaxed = true)
    private val reject = mockk<RejectApplicationUseCase>(relaxed = true)
    private val issuePolicy = mockk<IssueInsurancePolicyUseCase>(relaxed = true)
    private val orderBike = mockk<OrderBikeUseCase>()
    private val activateLeasing = mockk<ActivateLeasingUseCase>(relaxed = true)
    private val cancelPolicy = mockk<CancelInsurancePolicyUseCase>(relaxed = true)
    private val cancelContract = mockk<CancelContractUseCase>(relaxed = true)
    private val sendCancellationConfirmation = mockk<SendCancellationConfirmationUseCase>(relaxed = true)
    private val requestCancellation = mockk<RequestOrderCancellationUseCase>()
    private val bookCosts = mockk<BookCancellationCostsUseCase>(relaxed = true)

    /** Every use case behind a worker, so a scenario can confirm that no other one was called. */
    private val useCases: Array<Any>
        get() = arrayOf(
            sendContract, sendReminder, reject, issuePolicy, orderBike, activateLeasing,
            cancelPolicy, cancelContract, sendCancellationConfirmation, requestCancellation, bookCosts,
        )

    @BeforeEach
    fun setUp() {
        // The job executor stays off by default; the TestJobExecutor runs the async continuations in the test thread.
        // The model references two listeners by expression (`#{bikeOrderAuditListener}`,
        // `#{clarifyAlternativeTaskListener}`) whose real beans live in the `engine-service` — listeners
        // run inside the engine and have no external-task equivalent, so they cannot be worker beans.
        // The standalone test engine has no Spring context, so a `MockExpressionManager` + `Mocks`
        // registers no-op stand-ins under those bean names, letting the topology test resolve (and thus
        // verify) the `delegateExpression`s without pulling in the engine module.
        engine = coverage.processEngine

        Mocks.register("bikeOrderAuditListener", ExecutionListener { /* stand-in: real bean in engine-service */ })
        Mocks.register("clarifyAlternativeTaskListener", TaskListener { /* stand-in: real bean in engine-service */ })

        init(engine)
        driver = BikeLeasingProcessDriver(engine)

        every { orderBike.orderBike(any(), any()) } returns OrderBikeUseCase.Response.Ordered(OrderId("ORDER-1"))
        workers = ExternalTaskWorkers(
            engine,
            listOf(
                SendContractWorker(sendContract),
                SendReminderMailWorker(sendReminder),
                SendRejectionWorker(reject),
                IssueInsurancePolicyWorker(issuePolicy),
                OrderBikeWorker(orderBike),
                ActivateLeasingWorker(activateLeasing),
                CancelPolicyWorker(cancelPolicy),
                CancelContractWorker(cancelContract),
                SendCancellationConfirmationWorker(sendCancellationConfirmation),
                RequestCancellationWorker(requestCancellation),
                BookCostsWorker(bookCosts),
            ),
        )
    }

    @AfterEach
    fun tearDown() {
        Mocks.reset()
    }

    companion object {
        @JvmField
        @RegisterExtension
        val coverage: ProcessEngineCoverageExtension = ProcessEngineCoverageExtension.builder(
            ProcessCoverageInMemProcessEngineConfiguration().apply {
                jdbcUrl = "jdbc:h2:mem:bikeleasing-process;DB_CLOSE_DELAY=1000"
                expressionManager = MockExpressionManager()
            },
        ).build()
    }

    @Test
    fun `happy path - contract signed, bike available, leasing becomes active`() {
        // given
        val businessKey = submitUntilBikeOrder() // signed and insured: the bike order waits for its worker
        val instance = driver.findInstance(businessKey)
        val application = ApplicationId.of(businessKey)

        // when
        workers.handle(ServiceTasks.BIKE_LEASING_ORDER_BIKE) // -> handover wait state
        reportHandoverAndActivate(businessKey) // -> end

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
                    .then { it.serviceTaskActivateLeasing }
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
            sendContract.sendContract(application, any())
            issuePolicy.issuePolicy(application, any())
            orderBike.orderBike(application, BikeId("BIKE-TEST"))
            activateLeasing.activate(application, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `escalation - contract not signed in time is escalated and rejected`() {
        // given
        val businessKey = submit(age = 35, income = 3500.0)
        val instance = driver.findInstance(businessKey)
        val application = ApplicationId.of(businessKey)

        // when
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CONTRACT) // -> signature wait state
        driver.fireTimer(FlowNodes.EventSignatureDeadline) // deadline -> escalation -> boundary -> rejection
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_REJECTION) // -> end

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
            sendContract.sendContract(application, any())
            reject.reject(application, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `not solvent - the DMN routes the application straight to rejection`() {
        // given
        // age below 18 cannot sign a leasing contract, so the DMN returns solvent = false
        val businessKey = submit(age = 15, income = 3500.0)
        val instance = driver.findInstance(businessKey)
        val application = ApplicationId.of(businessKey)

        // when
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_REJECTION) // -> end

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
            .hasNotPassed(
                FlowNodes.SubProcessConcludeContract.ELEMENT_ID,
                FlowNodes.EndEventLeasingActive.ELEMENT_ID,
            )

        verify(exactly = 1) {
            reject.reject(application, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `reminder - an unsigned contract gets one reminder before the deadline rejects it`() {
        // given
        val businessKey = submit(age = 35, income = 3500.0)
        val instance = driver.findInstance(businessKey)
        val application = ApplicationId.of(businessKey)

        // when
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CONTRACT) // -> signature wait state
        driver.fireTimer(FlowNodes.EventSignatureReminder) // non-interrupting -> reminder mail
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_REMINDER_MAIL)
        driver.fireTimer(FlowNodes.EventSignatureDeadline) // deadline -> escalation -> boundary -> rejection
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_REJECTION) // -> end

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
            sendContract.sendContract(application, any())
            sendReminder.sendSignatureReminder(application, any())
            reject.reject(application, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `abort - withdrawing the application compensates the completed steps`() {
        // given
        val businessKey = submitUntilBikeOrder() // signed and insured: the bike order waits for its worker
        val instance = driver.findInstance(businessKey)
        val application = ApplicationId.of(businessKey)

        // when
        workers.handle(ServiceTasks.BIKE_LEASING_ORDER_BIKE) // -> handover wait state
        driver.correlateMessage(Messages.MIRAVELO_APPLICATION_WITHDRAWN, businessKey) // -> compensation
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_POLICY)
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_CONTRACT)
        dealerCanCancelOrder(false) // the dealer refuses to cancel the order
        driver.completeUserTask(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID)
        workers.handle(ServiceTasks.BIKE_LEASING_BOOK_COSTS)
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CANCELLATION_CONFIRMATION) // -> end cancelled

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
                    .then { it.gatewayJoin }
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
            sendContract.sendContract(application, any())
            issuePolicy.issuePolicy(application, any())
            orderBike.orderBike(application, BikeId("BIKE-TEST"))
            cancelPolicy.cancelPolicy(application, any())
            cancelContract.cancelContract(application, any())
            requestCancellation.requestCancellation(OrderId("ORDER-1"))
            bookCosts.bookCosts(OrderId("ORDER-1"), any())
            sendCancellationConfirmation.sendCancellationConfirmation(application, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `bike unavailable - clarifying an alternative re-orders and leasing becomes active`() {
        // given
        val businessKey = submitUntilBikeOrder() // signed and insured: the bike order waits for its worker
        val instance = driver.findInstance(businessKey)
        val application = ApplicationId.of(businessKey)

        // when
        orderBikeWhileTheDealerHasNone() // -> parks on the clarify-alternative task
        acceptAlternative()
        workers.handle(ServiceTasks.BIKE_LEASING_ORDER_BIKE) // the re-order succeeds
        reportHandoverAndActivate(businessKey) // -> end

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
                    .then { it.serviceTaskActivateLeasing }
                    .then { it.endEventLeasingActive },
            )
            .hasNotPassed(
                FlowNodes.EndEventContractCancelled.ELEMENT_ID,
                FlowNodes.EndEventApplicationRejected.ELEMENT_ID,
            )

        verify(exactly = 1) {
            sendContract.sendContract(application, any())
            issuePolicy.issuePolicy(application, any())
            orderBike.orderBike(application, BikeId("BIKE-TEST"))
            orderBike.orderBike(application, BikeId("BIKE-ALT"))
            activateLeasing.activate(application, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `operation id - a redelivered external task keeps its activity instance, a new execution gets a new one`() {
        // given: the order of the bike is waiting for a worker
        val businessKey = submitUntilBikeOrder()
        val application = ApplicationId.of(businessKey)

        // when: a worker locks the order and its lock expires, then the order fails and is re-ordered
        val delivered = lockExternalTaskOnce(ServiceTasks.BIKE_LEASING_ORDER_BIKE)
        val redelivered = lockExternalTaskOnce(ServiceTasks.BIKE_LEASING_ORDER_BIKE)
        orderBikeWhileTheDealerHasNone() // -> parks on the clarify-alternative task
        acceptAlternative()
        val reordered = lockExternalTaskOnce(ServiceTasks.BIKE_LEASING_ORDER_BIKE)

        // then
        Assertions.assertThat(redelivered.activityInstanceId).isEqualTo(delivered.activityInstanceId)
        Assertions.assertThat(reordered.activityInstanceId).isNotEqualTo(delivered.activityInstanceId)

        verify(exactly = 1) {
            sendContract.sendContract(application, any())
            issuePolicy.issuePolicy(application, any())
            orderBike.orderBike(application, BikeId("BIKE-TEST"))
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `bike unavailable - declining the alternative reverses contract and policy without cancelling an order`() {
        // given
        val businessKey = submitUntilBikeUnavailable()
        val instance = driver.findInstance(businessKey)
        val application = ApplicationId.of(businessKey)

        // when
        driver.completeUserTask(
            FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID,
            mapOf(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.value to false),
        ) // -> compensation
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_POLICY)
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_CONTRACT)
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CANCELLATION_CONFIRMATION) // -> end cancelled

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
            sendContract.sendContract(application, any())
            issuePolicy.issuePolicy(application, any())
            orderBike.orderBike(application, BikeId("BIKE-TEST"))
            cancelPolicy.cancelPolicy(application, any())
            cancelContract.cancelContract(application, any())
            sendCancellationConfirmation.sendCancellationConfirmation(application, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `abort while clarifying an alternative - compensates contract and policy without cancelling an order`() {
        // given
        val businessKey = submitUntilBikeUnavailable()
        val instance = driver.findInstance(businessKey)
        val application = ApplicationId.of(businessKey)

        // when
        driver.correlateMessage(Messages.MIRAVELO_APPLICATION_WITHDRAWN, businessKey) // -> compensation
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_POLICY)
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_CONTRACT)
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CANCELLATION_CONFIRMATION) // -> end cancelled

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
            sendContract.sendContract(application, any())
            issuePolicy.issuePolicy(application, any())
            orderBike.orderBike(application, BikeId("BIKE-TEST"))
            cancelPolicy.cancelPolicy(application, any())
            cancelContract.cancelContract(application, any())
            sendCancellationConfirmation.sendCancellationConfirmation(application, any())
        }
        confirmVerified(*useCases)
    }

    @Test
    fun `abort after an accepted alternative - cancels the one placed order exactly once`() {
        // given
        val businessKey = submitUntilBikeUnavailable()
        val instance = driver.findInstance(businessKey)
        val application = ApplicationId.of(businessKey)

        // when
        acceptAlternative()
        workers.handle(ServiceTasks.BIKE_LEASING_ORDER_BIKE) // the re-order succeeds
        driver.correlateMessage(Messages.MIRAVELO_APPLICATION_WITHDRAWN, businessKey) // -> compensation
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_POLICY)
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_CONTRACT)
        dealerCanCancelOrder(true) // the dealer cancels the order
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CANCELLATION_CONFIRMATION) // -> end cancelled

        // then
        assertThat(instance).isEnded.hasPassed(FlowNodes.EndEventApplicationCancelled.ELEMENT_ID)
        val orderCancellations = engine.historyService.createHistoricProcessInstanceQuery()
            .processDefinitionKey(CancelBikeOrderProcessApi.PROCESS_ID.value)
            .count()
        Assertions.assertThat(orderCancellations).isEqualTo(1)

        verify(exactly = 1) {
            sendContract.sendContract(application, any())
            issuePolicy.issuePolicy(application, any())
            orderBike.orderBike(application, BikeId("BIKE-TEST"))
            orderBike.orderBike(application, BikeId("BIKE-ALT"))
            cancelPolicy.cancelPolicy(application, any())
            cancelContract.cancelContract(application, any())
            requestCancellation.requestCancellation(OrderId("ORDER-1"))
            sendCancellationConfirmation.sendCancellationConfirmation(application, any())
        }
        confirmVerified(*useCases)
    }

    /** Drives a submitted application through the signed contract and the issued policy: the bike order waits for its worker. */
    private fun submitUntilBikeOrder(): String {
        val businessKey = submit(age = 35, income = 3500.0)
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CONTRACT) // -> signature wait state
        driver.correlateMessage(Messages.MIRAVELO_CONTRACT_SIGNED, businessKey) // forks into insurance + bike order
        workers.handle(ServiceTasks.BIKE_LEASING_ISSUE_INSURANCE_POLICY)
        return businessKey
    }

    /** Reports the handover and lets the withdrawal period elapse: the leasing becomes active. */
    private fun reportHandoverAndActivate(businessKey: String) {
        driver.correlateMessage(Messages.MIRAVELO_HANDOVER_REPORTED, businessKey) // -> withdrawal-period timer
        driver.fireTimer(FlowNodes.EventWithdrawalPeriodElapsed)
        workers.handle(ServiceTasks.BIKE_LEASING_ACTIVATE_LEASING)
    }

    /** Drives a signed, insured application to the clarify-alternative task: the dealer has no bike. */
    private fun submitUntilBikeUnavailable(): String {
        val businessKey = submitUntilBikeOrder()
        orderBikeWhileTheDealerHasNone() // -> parks on the clarify-alternative task
        return businessKey
    }

    /** Locks the waiting external task of [topicName] and lets the lock lapse, as when a worker's completion is lost. */
    private fun lockExternalTaskOnce(topicName: String): ExternalTask {
        val task = checkNotNull(engine.externalTaskService.createExternalTaskQuery().topicName(topicName).notLocked().singleResult())
        engine.externalTaskService.lock(task.id, "lost-worker", 60_000L)
        engine.externalTaskService.unlock(task.id)
        return task
    }

    /** The dealer reports the bike as unavailable, so the order worker raises the BPMN error; a later re-order succeeds. */
    private fun orderBikeWhileTheDealerHasNone() {
        every { orderBike.orderBike(any(), any()) } returns OrderBikeUseCase.Response.Unavailable
        workers.handle(ServiceTasks.BIKE_LEASING_ORDER_BIKE)
        every { orderBike.orderBike(any(), any()) } returns OrderBikeUseCase.Response.Ordered(OrderId("ORDER-1"))
    }

    /** The dealer answers whether the placed order can still be cancelled. */
    private fun dealerCanCancelOrder(possible: Boolean) {
        every { requestCancellation.requestCancellation(OrderId("ORDER-1")) } returns possible
        workers.handle(ServiceTasks.BIKE_LEASING_REQUEST_CANCELLATION)
    }

    private fun acceptAlternative() =
        driver.completeUserTask(
            FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID,
            mapOf(
                FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.value to true,
                FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.value to "BIKE-ALT",
            ),
        )

    /** Starts the process through its message start event, keyed by a fresh application business key. */
    private fun submit(age: Int, income: Double, bikeId: String = "BIKE-TEST"): String {
        val businessKey = UUID.randomUUID().toString()
        driver.startLeasing(businessKey, age = age, income = income, bikeId = bikeId)
        return businessKey
    }
}
