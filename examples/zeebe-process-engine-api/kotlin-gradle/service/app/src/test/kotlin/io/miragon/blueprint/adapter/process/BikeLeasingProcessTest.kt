package io.miragon.blueprint.adapter.process

import dev.bpmcrafters.processengine.worker.ProcessEngineWorker
import dev.bpmcrafters.processengine.worker.registrar.Jackson3VariableConverter
import dev.bpmcrafters.processengine.worker.registrar.ProcessEngineWorkerRegistrar
import dev.bpmcrafters.processengineapi.deploy.DeployBundleCommand
import dev.bpmcrafters.processengineapi.deploy.NamedResource
import dev.bpmcrafters.processengineapi.testing.config.UseProcessTestInitializer
import dev.bpmcrafters.processengineapi.testing.jgiven.ProcessScenarioTest
import dev.bpmcrafters.processengineapi.testing.jgiven.given
import dev.bpmcrafters.processengineapi.testing.jgiven.then
import dev.bpmcrafters.processengineapi.testing.jgiven.whenever
import io.camunda.process.test.api.CamundaProcessTest
import io.miragon.blueprint.adapter.inbound.zeebe.ActivateLeasingWorker
import io.miragon.blueprint.adapter.inbound.zeebe.BookCostsWorker
import io.miragon.blueprint.adapter.inbound.zeebe.CancelContractWorker
import io.miragon.blueprint.adapter.inbound.zeebe.CancelPolicyWorker
import io.miragon.blueprint.adapter.inbound.zeebe.IssueInsurancePolicyWorker
import io.miragon.blueprint.adapter.inbound.zeebe.OrderBikeWorker
import io.miragon.blueprint.adapter.inbound.zeebe.RequestCancellationWorker
import io.miragon.blueprint.adapter.inbound.zeebe.SendCancellationConfirmationWorker
import io.miragon.blueprint.adapter.inbound.zeebe.SendContractWorker
import io.miragon.blueprint.adapter.inbound.zeebe.SendRejectionWorker
import io.miragon.blueprint.adapter.inbound.zeebe.SendReminderMailWorker
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes
import io.miragon.blueprint.adapter.process.LeasingActions.Companion.REQUESTED_BIKE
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
import io.miragon.blueprint.domain.bike.BikeUnavailableException
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.bpmn.runtime.path.ProcessPath
import io.miragon.bpmn.runtime.path.enter
import io.miragon.bpmn.runtime.path.inside
import io.miragon.bpmn.runtime.path.interruptedBy
import io.miragon.bpmn.runtime.path.onto
import io.miragon.bpmn.runtime.path.then
import io.miragon.bpmn.runtime.path.throwingCompensation
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import java.time.Duration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule

/**
 * Drives the deployed models end-to-end with process-engine-api-testing, without a Spring context.
 * `@CamundaProcessTest` starts one Camunda 8 runtime for the class, resets its clock and data after each scenario
 * and writes the coverage report; [CamundaProcessTestInitializer] gives each scenario a client of its own. The
 * test deploys the models, registers the application's real `@ProcessEngineWorker` beans on mocked use cases and
 * opens their job workers. A scenario only sends business events, lets time pass and waits.
 */
@CamundaProcessTest
@ExtendWith(CamundaProcessTestBridge::class)
@UseProcessTestInitializer(CamundaProcessTestInitializer.QUALIFIER)
class BikeLeasingProcessTest : ProcessScenarioTest<LeasingActions, LeasingAssertions>() {

    private val rejectApplicationUseCase = mockk<RejectApplicationUseCase>(relaxed = true)
    private val sendContractUseCase = mockk<SendContractUseCase>(relaxed = true)
    private val cancelContractUseCase = mockk<CancelContractUseCase>(relaxed = true)
    private val issueInsurancePolicyUseCase = mockk<IssueInsurancePolicyUseCase>(relaxed = true)
    private val cancelInsurancePolicyUseCase = mockk<CancelInsurancePolicyUseCase>(relaxed = true)
    private val sendSignatureReminderUseCase = mockk<SendSignatureReminderUseCase>(relaxed = true)
    private val sendCancellationConfirmationUseCase = mockk<SendCancellationConfirmationUseCase>(relaxed = true)
    private val requestOrderCancellationUseCase = mockk<RequestOrderCancellationUseCase>(relaxed = true)
    private val bookCancellationCostsUseCase = mockk<BookCancellationCostsUseCase>(relaxed = true)
    private val orderBikeUseCase = mockk<OrderBikeUseCase>(relaxed = true)
    private val activateLeasingUseCase = mockk<ActivateLeasingUseCase>(relaxed = true)

    private val id = ApplicationId.new()

    @BeforeEach
    fun setUp() {
        every { orderBikeUseCase.orderBike(any(), any()) } returns OrderId("ORDER-1")
        deployModels()
        registerWorkers()
    }

    private fun deployModels() {
        val models = listOf("bpmn/bike-leasing.bpmn", "bpmn/cancel-bike-order.bpmn", "dmn/check-credit-rating.dmn")
        processTestContext.runtime().deploymentApi().deploy(DeployBundleCommand(models.map { NamedResource.fromClasspath(it) })).get()
    }

    /** The application's workers, wired by hand as Spring would; fails at once when a service task has none. */
    private fun registerWorkers() {
        val registrar =
            ProcessEngineWorkerRegistrar(
                processTestContext.runtime().taskSubscriptionApi(),
                processTestContext.runtime().serviceTaskCompletionApi(),
                Jackson3VariableConverter(JsonMapper.builder().addModule(KotlinModule.Builder().build()).build()),
            )
        val workers = listOf(
            ActivateLeasingWorker(activateLeasingUseCase),
            BookCostsWorker(bookCancellationCostsUseCase),
            CancelContractWorker(cancelContractUseCase),
            CancelPolicyWorker(cancelInsurancePolicyUseCase),
            IssueInsurancePolicyWorker(issueInsurancePolicyUseCase),
            OrderBikeWorker(orderBikeUseCase),
            RequestCancellationWorker(requestOrderCancellationUseCase),
            SendCancellationConfirmationWorker(sendCancellationConfirmationUseCase),
            SendContractWorker(sendContractUseCase),
            SendRejectionWorker(rejectApplicationUseCase),
            SendReminderMailWorker(sendSignatureReminderUseCase),
        )
        val topics = workers.flatMap { worker -> worker.javaClass.methods.mapNotNull { it.getAnnotation(ProcessEngineWorker::class.java)?.topic } }
        assertThat(topics).`as`("one worker per service task").containsExactlyInAnyOrderElementsOf(ServiceTasks.all)
        workers.forEach(registrar::register)
        (processTestContext as CamundaProcessTestScenarioContext).openJobWorkers()
    }

    @Test
    fun `happy path - contract signed, bike available, leasing becomes active`() {
        given {
            applicationIsReceived(id, age = 35, income = 3500.0)
        }
        whenever {
            processWaitsAt(FlowNodes.GatewayAwaitSignature)
            messageArrives(Messages.MIRAVELO_CONTRACT_SIGNED, id)
            processWaitsAt(FlowNodes.EventHandoverReported)
            messageArrives(Messages.MIRAVELO_HANDOVER_REPORTED, id)
            processWaitsAt(FlowNodes.EventWithdrawalPeriodElapsed)
            timePasses(Duration.ofDays(14))
        }
        then {
            processIsFinished()
            processHasPassedInOrder(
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
            processHasPassedInOrder(
                ProcessPath.from(FlowNodes.GatewayFork)
                    .then { it.gatewayBikeSourceJoin }
                    .then { it.serviceTaskOrderBike }
                    .then { it.gatewayJoin },
            )
            processHasNotPassed(
                FlowNodes.EventBikeUnavailable,
                FlowNodes.EndEventApplicationRejected,
                FlowNodes.EndEventApplicationCancelled,
                FlowNodes.EndEventContractCancelled,
            )
        }

        verify(exactly = 1) { sendContractUseCase.sendContract(id) }
        verify(exactly = 1) { issueInsurancePolicyUseCase.issuePolicy(id) }
        verify(exactly = 1) { activateLeasingUseCase.activate(id) }
    }

    @Test
    fun `escalation - contract not signed in time is escalated and rejected`() {
        given {
            applicationIsReceived(id, age = 35, income = 3500.0)
        }
        whenever {
            processWaitsAt(FlowNodes.GatewayAwaitSignature)
            timePasses(Duration.ofDays(14))
        }
        then {
            processIsFinished()
            processHasPassedInOrder(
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
            processHasNotPassed(FlowNodes.EndEventLeasingActive)
        }

        verify(exactly = 1) { rejectApplicationUseCase.reject(id) }
    }

    @Test
    fun `not solvent - the DMN routes the application straight to rejection`() {
        given {
            // age below 18 cannot sign a leasing contract, so the DMN returns solvent = false
            applicationIsReceived(id, age = 15, income = 3500.0)
        }
        then {
            processIsFinished()
            processHasPassedInOrder(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .then { it.gatewayRejectionJoin }
                    .then { it.serviceTaskSendRejection }
                    .then { it.endEventApplicationRejected },
            )
            processHasNotPassed(FlowNodes.SubProcessConcludeContract)
        }

        verify(exactly = 1) { rejectApplicationUseCase.reject(id) }
        verify(exactly = 0) { sendContractUseCase.sendContract(any()) }
    }

    @Test
    fun `reminder - an unsigned contract gets one reminder before the deadline rejects it`() {
        given {
            applicationIsReceived(id, age = 35, income = 3500.0)
        }
        whenever {
            processWaitsAt(FlowNodes.GatewayAwaitSignature)
            timePasses(Duration.ofDays(7))
            processPasses(FlowNodes.EndEventProspectReminded)
            timePasses(Duration.ofDays(7))
        }
        then {
            processIsFinished()
            processHasPassedInOrder(
                ProcessPath.from(FlowNodes.StartEventLeasingRequestReceived)
                    .then { it.businessRuleTaskCheckCreditRating }
                    .then { it.gatewayIsSolvent }
                    .onto { it.subProcessConcludeContract }
                    .interruptedBy(FlowNodes.SubProcessConcludeContract) { it.eventSignatureReminder }
                    .then { it.serviceTaskSendReminderMail }
                    .then { it.endEventProspectReminded },
            )
            processHasPassed(FlowNodes.EndEventApplicationRejected.id.value)
        }

        verify(exactly = 1) { sendSignatureReminderUseCase.sendSignatureReminder(id) }
        verify(exactly = 1) { rejectApplicationUseCase.reject(id) }
    }

    @Test
    fun `abort - withdrawing the application compensates the completed steps`() {
        every { requestOrderCancellationUseCase.requestCancellation(any()) } returns false

        given {
            applicationIsReceived(id, age = 35, income = 3500.0)
            processWaitsAt(FlowNodes.GatewayAwaitSignature)
            messageArrives(Messages.MIRAVELO_CONTRACT_SIGNED, id)
            processWaitsAt(FlowNodes.EventHandoverReported)
        }
        whenever {
            messageArrives(Messages.MIRAVELO_APPLICATION_WITHDRAWN, id)
            returnIsClarified()
        }
        then {
            processIsFinished()
            processHasPassed(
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
            processHasNotPassed(FlowNodes.EndEventLeasingActive)
        }

        // External-task delivery is at-least-once: while compensation runs several handlers in parallel, an
        // optimistic-locking retry can run a handler that already ran once more, so a worker's use case may be
        // invoked more than once (workers are expected to be idempotent). The process still ends correctly.
        verify(atLeast = 1) { cancelContractUseCase.cancelContract(id) }
        verify(atLeast = 1) { cancelInsurancePolicyUseCase.cancelPolicy(id) }
        verify(atLeast = 1) { sendCancellationConfirmationUseCase.sendCancellationConfirmation(id) }
        verify(exactly = 1) { bookCancellationCostsUseCase.bookCosts(OrderId("ORDER-1")) }
    }

    @Test
    fun `bike unavailable - clarifying an alternative re-orders and leasing becomes active`() {
        given {
            bikeIsUnavailable()
        }
        whenever {
            processWaitsAt(FlowNodes.UserTaskClarifyAlternative)
            alternativeIsAccepted(BikeId("BIKE-ALT"))
            processWaitsAt(FlowNodes.EventHandoverReported)
            messageArrives(Messages.MIRAVELO_HANDOVER_REPORTED, id)
            processWaitsAt(FlowNodes.EventWithdrawalPeriodElapsed)
            timePasses(Duration.ofDays(14))
        }
        then {
            processIsFinished()
            processHasPassedInOrder(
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
            processHasNotPassed(FlowNodes.EndEventContractCancelled, FlowNodes.EndEventApplicationRejected)
        }

        verifyOrder {
            orderBikeUseCase.orderBike(id, REQUESTED_BIKE)
            orderBikeUseCase.orderBike(id, BikeId("BIKE-ALT"))
        }
    }

    @Test
    fun `bike unavailable - declining the alternative reverses contract and policy without cancelling an order`() {
        given {
            bikeIsUnavailable()
        }
        whenever {
            processWaitsAt(FlowNodes.UserTaskClarifyAlternative)
            alternativeIsDeclined()
        }
        then {
            processIsFinished()
            processHasPassed(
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
            processHasNotPassed(FlowNodes.CallActivityCancelBikeOrder, FlowNodes.EndEventLeasingActive)
        }

        verify(atLeast = 1) { sendCancellationConfirmationUseCase.sendCancellationConfirmation(id) }
        verify(exactly = 0) { requestOrderCancellationUseCase.requestCancellation(any()) }
    }

    @Test
    fun `abort while clarifying an alternative - compensates contract and policy without cancelling an order`() {
        given {
            bikeIsUnavailable()
            processWaitsAt(FlowNodes.UserTaskClarifyAlternative)
        }
        whenever {
            messageArrives(Messages.MIRAVELO_APPLICATION_WITHDRAWN, id)
        }
        then {
            processIsFinished()
            processHasPassed(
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
            processHasNotPassed(FlowNodes.CallActivityCancelBikeOrder)
        }

        verify(exactly = 0) { requestOrderCancellationUseCase.requestCancellation(any()) }
    }

    @Test
    fun `abort after an accepted alternative - cancels the one placed order exactly once`() {
        every { requestOrderCancellationUseCase.requestCancellation(any()) } returns true

        given {
            bikeIsUnavailable()
            processWaitsAt(FlowNodes.UserTaskClarifyAlternative)
            alternativeIsAccepted(BikeId("BIKE-ALT"))
            processWaitsAt(FlowNodes.EventHandoverReported)
        }
        whenever {
            // the dealer cancels the order, so there is no return to clarify
            messageArrives(Messages.MIRAVELO_APPLICATION_WITHDRAWN, id)
        }
        then {
            processIsFinished()
            processHasPassed(FlowNodes.CallActivityCancelBikeOrder.id.value, FlowNodes.EndEventApplicationCancelled.id.value)
        }

        verify(exactly = 1) { requestOrderCancellationUseCase.requestCancellation(any()) }
        verify(exactly = 1) { requestOrderCancellationUseCase.requestCancellation(OrderId("ORDER-2")) }
        verify(exactly = 0) { bookCancellationCostsUseCase.bookCosts(any()) }
    }

    /** A signed, insured application whose bike the dealer cannot deliver; the alternative is in stock. */
    private fun LeasingActions.bikeIsUnavailable() {
        every { orderBikeUseCase.orderBike(any(), REQUESTED_BIKE) } throws BikeUnavailableException(REQUESTED_BIKE)
        every { orderBikeUseCase.orderBike(any(), BikeId("BIKE-ALT")) } returns OrderId("ORDER-2")
        applicationIsReceived(id, age = 35, income = 3500.0)
        processWaitsAt(FlowNodes.GatewayAwaitSignature)
        messageArrives(Messages.MIRAVELO_CONTRACT_SIGNED, id)
    }
}
