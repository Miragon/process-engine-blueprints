package io.miragon.blueprint.adapter.process;

import static io.miragon.blueprint.adapter.process.LeasingActions.REQUESTED_BIKE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import dev.bpmcrafters.processengine.worker.ProcessEngineWorker;
import dev.bpmcrafters.processengine.worker.registrar.Jackson3VariableConverter;
import dev.bpmcrafters.processengine.worker.registrar.ProcessEngineWorkerRegistrar;
import dev.bpmcrafters.processengineapi.deploy.DeployBundleCommand;
import dev.bpmcrafters.processengineapi.deploy.NamedResource;
import dev.bpmcrafters.processengineapi.testing.config.UseProcessTestInitializer;
import dev.bpmcrafters.processengineapi.testing.jgiven.ProcessScenarioTest;
import io.camunda.process.test.api.CamundaProcessTest;
import io.miragon.blueprint.adapter.inbound.zeebe.ActivateLeasingWorker;
import io.miragon.blueprint.adapter.inbound.zeebe.BookCostsWorker;
import io.miragon.blueprint.adapter.inbound.zeebe.CancelContractWorker;
import io.miragon.blueprint.adapter.inbound.zeebe.CancelPolicyWorker;
import io.miragon.blueprint.adapter.inbound.zeebe.IssueInsurancePolicyWorker;
import io.miragon.blueprint.adapter.inbound.zeebe.OrderBikeWorker;
import io.miragon.blueprint.adapter.inbound.zeebe.RequestCancellationWorker;
import io.miragon.blueprint.adapter.inbound.zeebe.SendCancellationConfirmationWorker;
import io.miragon.blueprint.adapter.inbound.zeebe.SendContractWorker;
import io.miragon.blueprint.adapter.inbound.zeebe.SendRejectionWorker;
import io.miragon.blueprint.adapter.inbound.zeebe.SendReminderMailWorker;
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import io.miragon.blueprint.application.port.inbound.ActivateLeasingUseCase;
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase;
import io.miragon.blueprint.application.port.inbound.CancelContractUseCase;
import io.miragon.blueprint.application.port.inbound.CancelInsurancePolicyUseCase;
import io.miragon.blueprint.application.port.inbound.IssueInsurancePolicyUseCase;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.inbound.RejectApplicationUseCase;
import io.miragon.blueprint.application.port.inbound.RequestOrderCancellationUseCase;
import io.miragon.blueprint.application.port.inbound.SendCancellationConfirmationUseCase;
import io.miragon.blueprint.application.port.inbound.SendContractUseCase;
import io.miragon.blueprint.application.port.inbound.SendSignatureReminderUseCase;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.bike.BikeUnavailableException;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.bpmn.runtime.path.PathWalk;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Drives the deployed models end-to-end with process-engine-api-testing, without a Spring context.
 * {@code @CamundaProcessTest} starts one Camunda 8 runtime for the class, resets its clock and data after each
 * scenario and writes the coverage report; {@link CamundaProcessTestInitializer} gives each scenario a client of its
 * own. The test deploys the models, registers the application's real {@code @ProcessEngineWorker} beans on mocked
 * use cases and opens their job workers. A scenario only sends business events, lets time pass and waits.
 */
@CamundaProcessTest
@ExtendWith(CamundaProcessTestBridge.class)
@UseProcessTestInitializer(qualifier = CamundaProcessTestInitializer.QUALIFIER)
class BikeLeasingProcessTest extends ProcessScenarioTest<LeasingActions, LeasingAssertions> {

    private static final BikeId ALTERNATIVE_BIKE = new BikeId("BIKE-ALT");

    private static final List<String> MODELS =
        List.of("bpmn/bike-leasing.bpmn", "bpmn/cancel-bike-order.bpmn", "dmn/check-credit-rating.dmn");

    private final RejectApplicationUseCase rejectApplicationUseCase = mock(RejectApplicationUseCase.class);
    private final SendContractUseCase sendContractUseCase = mock(SendContractUseCase.class);
    private final CancelContractUseCase cancelContractUseCase = mock(CancelContractUseCase.class);
    private final IssueInsurancePolicyUseCase issueInsurancePolicyUseCase = mock(IssueInsurancePolicyUseCase.class);
    private final CancelInsurancePolicyUseCase cancelInsurancePolicyUseCase = mock(CancelInsurancePolicyUseCase.class);
    private final SendSignatureReminderUseCase sendSignatureReminderUseCase = mock(SendSignatureReminderUseCase.class);
    private final SendCancellationConfirmationUseCase sendCancellationConfirmationUseCase = mock(SendCancellationConfirmationUseCase.class);
    private final RequestOrderCancellationUseCase requestOrderCancellationUseCase = mock(RequestOrderCancellationUseCase.class);
    private final BookCancellationCostsUseCase bookCancellationCostsUseCase = mock(BookCancellationCostsUseCase.class);
    private final OrderBikeUseCase orderBikeUseCase = mock(OrderBikeUseCase.class);
    private final ActivateLeasingUseCase activateLeasingUseCase = mock(ActivateLeasingUseCase.class);

    private final ApplicationId id = ApplicationId.newId();

    @BeforeEach
    void setUp() throws Exception {
        doReturn(new OrderId("ORDER-1")).when(orderBikeUseCase).orderBike(any(), any());
        deployModels();
        registerWorkers();
    }

    private void deployModels() throws Exception {
        List<NamedResource> resources = MODELS.stream().map(NamedResource.Companion::fromClasspath).toList();
        processTestContext.runtime().deploymentApi().deploy(new DeployBundleCommand(resources, null)).get();
    }

    /** The application's workers, wired by hand as Spring would; fails at once when a service task has none. */
    private void registerWorkers() {
        ProcessEngineWorkerRegistrar registrar =
            new ProcessEngineWorkerRegistrar(
                processTestContext.runtime().taskSubscriptionApi(),
                processTestContext.runtime().serviceTaskCompletionApi(),
                new Jackson3VariableConverter(JsonMapper.builder().build()));
        List<Object> workers = List.of(
            new ActivateLeasingWorker(activateLeasingUseCase),
            new BookCostsWorker(bookCancellationCostsUseCase),
            new CancelContractWorker(cancelContractUseCase),
            new CancelPolicyWorker(cancelInsurancePolicyUseCase),
            new IssueInsurancePolicyWorker(issueInsurancePolicyUseCase),
            new OrderBikeWorker(orderBikeUseCase),
            new RequestCancellationWorker(requestOrderCancellationUseCase),
            new SendCancellationConfirmationWorker(sendCancellationConfirmationUseCase),
            new SendContractWorker(sendContractUseCase),
            new SendRejectionWorker(rejectApplicationUseCase),
            new SendReminderMailWorker(sendSignatureReminderUseCase));
        List<String> topics = workers.stream()
            .flatMap(worker -> Arrays.stream(worker.getClass().getMethods()))
            .map(method -> method.getAnnotation(ProcessEngineWorker.class))
            .filter(Objects::nonNull)
            .map(ProcessEngineWorker::topic)
            .toList();
        assertThat(topics).as("one worker per service task").containsExactlyInAnyOrderElementsOf(ServiceTasks.all());
        workers.forEach(registrar::register);
        ((CamundaProcessTestScenarioContext) processTestContext).openJobWorkers();
    }

    @Test
    @DisplayName("happy path - contract signed, bike available, leasing becomes active")
    void happyPathContractSignedBikeAvailableLeasingBecomesActive() {
        given()
            .applicationIsReceived(id, 35, 3500.0);
        when()
            .processWaitsAt(FlowNodes.GatewayAwaitSignature.INSTANCE)
            .messageArrives(Messages.MIRAVELO_CONTRACT_SIGNED, id)
            .processWaitsAt(FlowNodes.EventHandoverReported.INSTANCE)
            .messageArrives(Messages.MIRAVELO_HANDOVER_REPORTED, id)
            .processWaitsAt(FlowNodes.EventWithdrawalPeriodElapsed.INSTANCE)
            .timePasses(Duration.ofDays(14));
        then()
            .processIsFinished()
            .processHasPassedInOrder(
                PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                    .then(next -> next.businessRuleTaskCheckCreditRating())
                    .then(next -> next.gatewayIsSolvent())
                    .onto(next -> next.subProcessConcludeContract())
                    .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, start ->
                        PathWalk.from(start.startEventCustomerEligible())
                            .then(next -> next.serviceTaskSendContract())
                            .then(next -> next.gatewayAwaitSignature())
                            .then(next -> next.eventContractSigned())
                            .end(next -> next.endEventContractValid()))
                    .then(next -> next.gatewayFork())
                    .then(next -> next.serviceTaskIssueInsurancePolicy())
                    .then(next -> next.gatewayJoin())
                    .then(next -> next.eventHandoverReported())
                    .then(next -> next.eventWithdrawalPeriodElapsed())
                    .then(next -> next.serviceTaskActivateLeasing())
                    .end(next -> next.endEventLeasingActive()))
            .processHasPassedInOrder(
                PathWalk.from(FlowNodes.GatewayFork.INSTANCE)
                    .then(next -> next.gatewayBikeSourceJoin())
                    .then(next -> next.serviceTaskOrderBike())
                    .then(next -> next.gatewayJoin()))
            .processHasNotPassed(
                FlowNodes.EventBikeUnavailable.INSTANCE,
                FlowNodes.EndEventApplicationRejected.INSTANCE,
                FlowNodes.EndEventApplicationCancelled.INSTANCE,
                FlowNodes.EndEventContractCancelled.INSTANCE);

        verify(sendContractUseCase, times(1)).sendContract(id);
        verify(issueInsurancePolicyUseCase, times(1)).issuePolicy(id);
        verify(activateLeasingUseCase, times(1)).activate(id);
    }

    @Test
    @DisplayName("escalation - contract not signed in time is escalated and rejected")
    void escalationContractNotSignedInTimeIsEscalatedAndRejected() {
        given()
            .applicationIsReceived(id, 35, 3500.0);
        when()
            .processWaitsAt(FlowNodes.GatewayAwaitSignature.INSTANCE)
            .timePasses(Duration.ofDays(14));
        then()
            .processIsFinished()
            .processHasPassedInOrder(
                PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                    .then(next -> next.businessRuleTaskCheckCreditRating())
                    .then(next -> next.gatewayIsSolvent())
                    .onto(next -> next.subProcessConcludeContract())
                    .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, start ->
                        PathWalk.from(start.startEventCustomerEligible())
                            .then(next -> next.serviceTaskSendContract())
                            .then(next -> next.gatewayAwaitSignature())
                            .then(next -> next.eventSignatureDeadline())
                            .end(next -> next.endEventNotSigned()))
                    .interruptedBy(
                        FlowNodes.SubProcessConcludeContract.INSTANCE,
                        next -> next.eventContractNotSigned())
                    .then(next -> next.gatewayRejectionJoin())
                    .then(next -> next.serviceTaskSendRejection())
                    .end(next -> next.endEventApplicationRejected()))
            .processHasNotPassed(FlowNodes.EndEventLeasingActive.INSTANCE);

        verify(rejectApplicationUseCase, times(1)).reject(id);
    }

    @Test
    @DisplayName("not solvent - the DMN routes the application straight to rejection")
    void notSolventTheDmnRoutesTheApplicationStraightToRejection() {
        // age below 18 cannot sign a leasing contract, so the DMN returns solvent = false
        given()
            .applicationIsReceived(id, 15, 3500.0);
        then()
            .processIsFinished()
            .processHasPassedInOrder(
                PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                    .then(next -> next.businessRuleTaskCheckCreditRating())
                    .then(next -> next.gatewayIsSolvent())
                    .then(next -> next.gatewayRejectionJoin())
                    .then(next -> next.serviceTaskSendRejection())
                    .end(next -> next.endEventApplicationRejected()))
            .processHasNotPassed(FlowNodes.SubProcessConcludeContract.INSTANCE);

        verify(rejectApplicationUseCase, times(1)).reject(id);
        verify(sendContractUseCase, never()).sendContract(any());
    }

    @Test
    @DisplayName("reminder - an unsigned contract gets one reminder before the deadline rejects it")
    void reminderAnUnsignedContractGetsOneReminderBeforeTheDeadlineRejectsIt() {
        given()
            .applicationIsReceived(id, 35, 3500.0);
        when()
            .processWaitsAt(FlowNodes.GatewayAwaitSignature.INSTANCE)
            .timePasses(Duration.ofDays(7))
            .processPasses(FlowNodes.EndEventProspectReminded.INSTANCE)
            .timePasses(Duration.ofDays(7));
        then()
            .processIsFinished()
            .processHasPassedInOrder(
                PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                    .then(next -> next.businessRuleTaskCheckCreditRating())
                    .then(next -> next.gatewayIsSolvent())
                    .onto(next -> next.subProcessConcludeContract())
                    .interruptedBy(
                        FlowNodes.SubProcessConcludeContract.INSTANCE,
                        next -> next.eventSignatureReminder())
                    .then(next -> next.serviceTaskSendReminderMail())
                    .end(next -> next.endEventProspectReminded()))
            .processHasPassed(FlowNodes.EndEventApplicationRejected.ELEMENT_ID);

        verify(sendSignatureReminderUseCase, times(1)).sendSignatureReminder(id);
        verify(rejectApplicationUseCase, times(1)).reject(id);
    }

    @Test
    @DisplayName("abort - withdrawing the application compensates the completed steps")
    void abortWithdrawingTheApplicationCompensatesTheCompletedSteps() {
        doReturn(false).when(requestOrderCancellationUseCase).requestCancellation(any());

        given()
            .applicationIsReceived(id, 35, 3500.0)
            .processWaitsAt(FlowNodes.GatewayAwaitSignature.INSTANCE)
            .messageArrives(Messages.MIRAVELO_CONTRACT_SIGNED, id)
            .processWaitsAt(FlowNodes.EventHandoverReported.INSTANCE);
        when()
            .messageArrives(Messages.MIRAVELO_APPLICATION_WITHDRAWN, id)
            .returnIsClarified();
        then()
            .processIsFinished()
            .processHasPassed(
                PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                    .then(next -> next.businessRuleTaskCheckCreditRating())
                    .then(next -> next.gatewayIsSolvent())
                    .onto(next -> next.subProcessConcludeContract())
                    .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, start ->
                        PathWalk.from(start.startEventCustomerEligible())
                            .then(next -> next.serviceTaskSendContract())
                            .then(next -> next.gatewayAwaitSignature())
                            .then(next -> next.eventContractSigned())
                            .end(next -> next.endEventContractValid()))
                    .then(next -> next.gatewayFork())
                    .then(next -> next.gatewayBikeSourceJoin())
                    .then(next -> next.serviceTaskOrderBike())
                    .then(next -> next.gatewayJoin())
                    .enter(FlowNodes.SubProcessApplicationWithdrawn.INSTANCE, start -> start.startEventApplicationWithdrawn())
                    .then(next -> next.eventReverseApplication())
                    .throwingCompensation(
                        FlowNodes.EventCompensateContract.INSTANCE,
                        next -> next.serviceTaskCancelContract())
                    .throwingCompensation(
                        FlowNodes.EventCompensateInsurance.INSTANCE,
                        next -> next.serviceTaskCancelPolicy())
                    .throwingCompensation(
                        FlowNodes.EventCompensateOrder.INSTANCE,
                        next -> next.callActivityCancelBikeOrder())
                    .then(next -> next.serviceTaskSendCancellationConfirmation())
                    .end(next -> next.endEventApplicationCancelled()))
            .processHasNotPassed(FlowNodes.EndEventLeasingActive.INSTANCE);

        // External-task delivery is at-least-once: while compensation runs several handlers in parallel, an
        // optimistic-locking retry can run a handler that already ran once more, so a worker's use case may be
        // invoked more than once (workers are expected to be idempotent). The process still ends correctly.
        verify(cancelContractUseCase, atLeastOnce()).cancelContract(id);
        verify(cancelInsurancePolicyUseCase, atLeastOnce()).cancelPolicy(id);
        verify(sendCancellationConfirmationUseCase, atLeastOnce()).sendCancellationConfirmation(id);
        verify(bookCancellationCostsUseCase, times(1)).bookCosts(new OrderId("ORDER-1"));
    }

    @Test
    @DisplayName("bike unavailable - clarifying an alternative re-orders and leasing becomes active")
    void bikeUnavailableClarifyingAnAlternativeReOrdersAndLeasingBecomesActive() {
        bikeIsUnavailable();
        when()
            .processWaitsAt(FlowNodes.UserTaskClarifyAlternative.INSTANCE)
            .alternativeIsAccepted(ALTERNATIVE_BIKE)
            .processWaitsAt(FlowNodes.EventHandoverReported.INSTANCE)
            .messageArrives(Messages.MIRAVELO_HANDOVER_REPORTED, id)
            .processWaitsAt(FlowNodes.EventWithdrawalPeriodElapsed.INSTANCE)
            .timePasses(Duration.ofDays(14));
        then()
            .processIsFinished()
            .processHasPassedInOrder(
                PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                    .then(next -> next.businessRuleTaskCheckCreditRating())
                    .then(next -> next.gatewayIsSolvent())
                    .onto(next -> next.subProcessConcludeContract())
                    .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, start ->
                        PathWalk.from(start.startEventCustomerEligible())
                            .then(next -> next.serviceTaskSendContract())
                            .then(next -> next.gatewayAwaitSignature())
                            .then(next -> next.eventContractSigned())
                            .end(next -> next.endEventContractValid()))
                    .then(next -> next.gatewayFork())
                    .then(next -> next.gatewayBikeSourceJoin())
                    .then(next -> next.serviceTaskOrderBike())
                    .interruptedBy(
                        FlowNodes.ServiceTaskOrderBike.INSTANCE,
                        next -> next.eventBikeUnavailable())
                    .then(next -> next.userTaskClarifyAlternative())
                    .then(next -> next.gatewayAlternativeFound())
                    .then(next -> next.gatewayBikeSourceJoin())
                    .then(next -> next.serviceTaskOrderBike())
                    .then(next -> next.gatewayJoin())
                    .then(next -> next.eventHandoverReported())
                    .then(next -> next.eventWithdrawalPeriodElapsed())
                    .then(next -> next.serviceTaskActivateLeasing())
                    .end(next -> next.endEventLeasingActive()))
            .processHasNotPassed(
                FlowNodes.EndEventContractCancelled.INSTANCE,
                FlowNodes.EndEventApplicationRejected.INSTANCE);

        InOrder orders = inOrder(orderBikeUseCase);
        orders.verify(orderBikeUseCase).orderBike(id, REQUESTED_BIKE);
        orders.verify(orderBikeUseCase).orderBike(id, ALTERNATIVE_BIKE);
    }

    @Test
    @DisplayName("bike unavailable - declining the alternative reverses contract and policy without cancelling an order")
    void bikeUnavailableDecliningTheAlternativeReversesContractAndPolicyWithoutCancellingAnOrder() {
        bikeIsUnavailable();
        when()
            .processWaitsAt(FlowNodes.UserTaskClarifyAlternative.INSTANCE)
            .alternativeIsDeclined();
        then()
            .processIsFinished()
            .processHasPassed(
                PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                    .then(next -> next.businessRuleTaskCheckCreditRating())
                    .then(next -> next.gatewayIsSolvent())
                    .onto(next -> next.subProcessConcludeContract())
                    .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, start ->
                        PathWalk.from(start.startEventCustomerEligible())
                            .then(next -> next.serviceTaskSendContract())
                            .then(next -> next.gatewayAwaitSignature())
                            .then(next -> next.eventContractSigned())
                            .end(next -> next.endEventContractValid()))
                    .then(next -> next.gatewayFork())
                    .then(next -> next.gatewayBikeSourceJoin())
                    .then(next -> next.serviceTaskOrderBike())
                    .interruptedBy(
                        FlowNodes.ServiceTaskOrderBike.INSTANCE,
                        next -> next.eventBikeUnavailable())
                    .then(next -> next.userTaskClarifyAlternative())
                    .then(next -> next.gatewayAlternativeFound())
                    .then(next -> next.eventTriggerReversal())
                    .throwingCompensation(
                        FlowNodes.EventCompensateContract.INSTANCE,
                        next -> next.serviceTaskCancelContract())
                    .throwingCompensation(
                        FlowNodes.EventCompensateInsurance.INSTANCE,
                        next -> next.serviceTaskCancelPolicy())
                    .then(next -> next.serviceTaskConfirmContractCancellation())
                    .end(next -> next.endEventContractCancelled()))
            .processHasNotPassed(
                FlowNodes.CallActivityCancelBikeOrder.INSTANCE,
                FlowNodes.EndEventLeasingActive.INSTANCE);

        verify(sendCancellationConfirmationUseCase, atLeastOnce()).sendCancellationConfirmation(id);
        verify(requestOrderCancellationUseCase, never()).requestCancellation(any());
    }

    @Test
    @DisplayName("abort while clarifying an alternative - compensates contract and policy without cancelling an order")
    void abortWhileClarifyingAnAlternativeCompensatesContractAndPolicyWithoutCancellingAnOrder() {
        bikeIsUnavailable()
            .processWaitsAt(FlowNodes.UserTaskClarifyAlternative.INSTANCE);
        when()
            .messageArrives(Messages.MIRAVELO_APPLICATION_WITHDRAWN, id);
        then()
            .processIsFinished()
            .processHasPassed(
                PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                    .then(next -> next.businessRuleTaskCheckCreditRating())
                    .then(next -> next.gatewayIsSolvent())
                    .onto(next -> next.subProcessConcludeContract())
                    .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, start ->
                        PathWalk.from(start.startEventCustomerEligible())
                            .then(next -> next.serviceTaskSendContract())
                            .then(next -> next.gatewayAwaitSignature())
                            .then(next -> next.eventContractSigned())
                            .end(next -> next.endEventContractValid()))
                    .then(next -> next.gatewayFork())
                    .then(next -> next.gatewayBikeSourceJoin())
                    .then(next -> next.serviceTaskOrderBike())
                    .interruptedBy(
                        FlowNodes.ServiceTaskOrderBike.INSTANCE,
                        next -> next.eventBikeUnavailable())
                    .then(next -> next.userTaskClarifyAlternative())
                    .enter(FlowNodes.SubProcessApplicationWithdrawn.INSTANCE, start -> start.startEventApplicationWithdrawn())
                    .then(next -> next.eventReverseApplication())
                    .throwingCompensation(
                        FlowNodes.EventCompensateContract.INSTANCE,
                        next -> next.serviceTaskCancelContract())
                    .throwingCompensation(
                        FlowNodes.EventCompensateInsurance.INSTANCE,
                        next -> next.serviceTaskCancelPolicy())
                    .then(next -> next.serviceTaskSendCancellationConfirmation())
                    .end(next -> next.endEventApplicationCancelled()))
            .processHasNotPassed(FlowNodes.CallActivityCancelBikeOrder.INSTANCE);

        verify(requestOrderCancellationUseCase, never()).requestCancellation(any());
    }

    @Test
    @DisplayName("abort after an accepted alternative - cancels the one placed order exactly once")
    void abortAfterAnAcceptedAlternativeCancelsTheOnePlacedOrderExactlyOnce() {
        doReturn(true).when(requestOrderCancellationUseCase).requestCancellation(any());

        bikeIsUnavailable()
            .processWaitsAt(FlowNodes.UserTaskClarifyAlternative.INSTANCE)
            .alternativeIsAccepted(ALTERNATIVE_BIKE)
            .processWaitsAt(FlowNodes.EventHandoverReported.INSTANCE);
        when()
            // the dealer cancels the order, so there is no return to clarify
            .messageArrives(Messages.MIRAVELO_APPLICATION_WITHDRAWN, id);
        then()
            .processIsFinished()
            .processHasPassed(
                FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID,
                FlowNodes.EndEventApplicationCancelled.ELEMENT_ID);

        verify(requestOrderCancellationUseCase, times(1)).requestCancellation(any());
        verify(requestOrderCancellationUseCase, times(1)).requestCancellation(new OrderId("ORDER-2"));
        verify(bookCancellationCostsUseCase, never()).bookCosts(any());
    }

    /** A signed, insured application whose bike the dealer cannot deliver; the alternative is in stock. */
    private LeasingActions bikeIsUnavailable() {
        doThrow(new BikeUnavailableException(REQUESTED_BIKE)).when(orderBikeUseCase).orderBike(any(), eq(REQUESTED_BIKE));
        doReturn(new OrderId("ORDER-2")).when(orderBikeUseCase).orderBike(any(), eq(ALTERNATIVE_BIKE));
        return given()
            .applicationIsReceived(id, 35, 3500.0)
            .processWaitsAt(FlowNodes.GatewayAwaitSignature.INSTANCE)
            .messageArrives(Messages.MIRAVELO_CONTRACT_SIGNED, id);
    }
}
