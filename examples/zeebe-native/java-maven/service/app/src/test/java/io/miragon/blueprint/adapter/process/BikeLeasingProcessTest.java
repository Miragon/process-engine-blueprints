package io.miragon.blueprint.adapter.process;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.camunda.client.CamundaClient;
import io.camunda.client.api.search.response.ProcessInstance;
import io.camunda.client.api.search.response.UserTask;
import io.camunda.process.test.api.CamundaAssert;
import io.camunda.process.test.api.CamundaProcessTestContext;
import io.camunda.process.test.api.CamundaSpringProcessTest;
import io.camunda.process.test.api.assertions.ProcessInstanceSelector;
import io.camunda.process.test.api.assertions.ProcessInstanceSelectors;
import io.miragon.blueprint.adapter.outbound.zeebe.TaskInboxAdapter;
import io.miragon.blueprint.adapter.process.BikeLeasingProcessProcessApi.FlowNodes;
import io.miragon.blueprint.application.port.inbound.ActivateLeasingUseCase;
import io.miragon.blueprint.application.port.inbound.BookCancellationCostsUseCase;
import io.miragon.blueprint.application.port.inbound.CancelContractUseCase;
import io.miragon.blueprint.application.port.inbound.CancelInsurancePolicyUseCase;
import io.miragon.blueprint.application.port.inbound.IssueInsurancePolicyUseCase;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase;
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response;
import io.miragon.blueprint.application.port.inbound.RejectApplicationUseCase;
import io.miragon.blueprint.application.port.inbound.RequestOrderCancellationUseCase;
import io.miragon.blueprint.application.port.inbound.SendCancellationConfirmationUseCase;
import io.miragon.blueprint.application.port.inbound.SendContractUseCase;
import io.miragon.blueprint.application.port.inbound.SendSignatureReminderUseCase;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.application.port.outbound.TaskInboxPort;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.CustomerName;
import io.miragon.blueprint.domain.leasing.Email;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.bpmn.runtime.path.PathWalk;
import io.miragon.common.test.config.TestProcessEngineConfiguration;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Process test for the MiraVelo Bike-Leasing process on a real (in-container) Camunda 8 engine.
 * {@code @CamundaSpringProcessTest} starts the engine, the workers auto-register from their {@code @JobWorker}
 * annotations, and the use cases are mocked so we assert the <em>process</em> behaviour. Because Zeebe drives
 * itself asynchronously, {@code CamundaAssert} (which polls until a timeout) doubles as the synchronisation
 * mechanism: asserting a wait-state element has completed is how we wait for it. Timers are advanced
 * with {@code processTestContext.increaseTime}, messages are published through the real process adapter, and
 * user tasks are completed through the test context.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@CamundaSpringProcessTest
@ActiveProfiles("test")
@Import(TestProcessEngineConfiguration.class)
class BikeLeasingProcessTest {

    @Autowired
    private CamundaClient camundaClient;

    @Autowired
    private CamundaProcessTestContext processTestContext;

    @Autowired
    private LeasingProcess process;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private TaskInboxAdapter inbox;

    @MockitoBean
    private RejectApplicationUseCase rejectApplicationUseCase;

    @MockitoBean
    private SendContractUseCase sendContractUseCase;

    @MockitoBean
    private CancelContractUseCase cancelContractUseCase;

    @MockitoBean
    private IssueInsurancePolicyUseCase issueInsurancePolicyUseCase;

    @MockitoBean
    private CancelInsurancePolicyUseCase cancelInsurancePolicyUseCase;

    @MockitoBean
    private SendSignatureReminderUseCase sendSignatureReminderUseCase;

    @MockitoBean
    private SendCancellationConfirmationUseCase sendCancellationConfirmationUseCase;

    @MockitoBean
    private RequestOrderCancellationUseCase requestOrderCancellationUseCase;

    @MockitoBean
    private BookCancellationCostsUseCase bookCancellationCostsUseCase;

    @MockitoBean
    private OrderBikeUseCase orderBikeUseCase;

    @MockitoBean
    private ActivateLeasingUseCase activateLeasingUseCase;

    /** Every use case behind the process, so a scenario can confirm that no other one was called. */
    private Object[] useCases() {
        return new Object[] {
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
        };
    }

    @BeforeEach
    void setUp() {
        when(orderBikeUseCase.orderBike(any(), any())).thenReturn(new Response.Ordered(new OrderId("ORDER-1")));
    }

    @Test
    @DisplayName("happy path - contract signed, bike available, leasing becomes active")
    void happyPathContractSignedBikeAvailableLeasingBecomesActive() {
        ApplicationId id = submit(35, 3500.0);
        long instanceKey = awaitProcessInstance();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        // wait until the contract was sent and the process parks on the await-signature gateway
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        inTransaction(() -> process.correlateContractSigned(id));

        // the fork runs insurance + bike order, then joins and parks on the handover message
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID, FlowNodes.ServiceTaskOrderBike.ELEMENT_ID);
        inTransaction(() -> process.correlateHandoverReported(id));

        // the 14-day withdrawal period elapses
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.EventHandoverReported.ELEMENT_ID);
        processTestContext.increaseTime(Duration.ofDays(14).plusHours(1));

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElementsInOrder(
                    PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                        .then(n -> n.businessRuleTaskCheckCreditRating())
                        .then(n -> n.gatewayIsSolvent())
                        .onto(n -> n.subProcessConcludeContract())
                        .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, s ->
                            PathWalk.from(s.startEventCustomerEligible())
                                .then(n -> n.serviceTaskSendContract())
                                .then(n -> n.gatewayAwaitSignature())
                                .then(n -> n.eventContractSigned())
                                .end(n -> n.endEventContractValid()))
                        .then(n -> n.gatewayFork())
                        .then(n -> n.serviceTaskIssueInsurancePolicy())
                        .then(n -> n.gatewayJoin())
                        .then(n -> n.eventHandoverReported())
                        .then(n -> n.eventWithdrawalPeriodElapsed())
                        .then(n -> n.serviceTaskActivateLeasing())
                        .end(n -> n.endEventLeasingActive()).getIds())
            .hasCompletedElementsInOrder(
                    PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                        .then(n -> n.businessRuleTaskCheckCreditRating())
                        .then(n -> n.gatewayIsSolvent())
                        .onto(n -> n.subProcessConcludeContract())
                        .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, s ->
                            PathWalk.from(s.startEventCustomerEligible())
                                .then(n -> n.serviceTaskSendContract())
                                .then(n -> n.gatewayAwaitSignature())
                                .then(n -> n.eventContractSigned())
                                .end(n -> n.endEventContractValid()))
                        .then(n -> n.gatewayFork())
                        .then(n -> n.gatewayBikeSourceJoin())
                        .then(n -> n.serviceTaskOrderBike())
                        .then(n -> n.gatewayJoin()).getIds())
            .hasNotActivatedElements(FlowNodes.EventBikeUnavailable.ELEMENT_ID);

        verify(sendContractUseCase).sendContract(eq(id), any());
        verify(issueInsurancePolicyUseCase).issuePolicy(eq(id), any());
        verify(orderBikeUseCase).orderBike(id, new BikeId("BIKE-TEST"));
        verify(activateLeasingUseCase).activate(eq(id), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("escalation - contract not signed in time is escalated and rejected")
    void escalationContractNotSignedInTimeIsEscalatedAndRejected() {
        ApplicationId id = submit(35, 3500.0);
        long instanceKey = awaitProcessInstance();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        // park on the await-signature gateway, then let the 14-day signature deadline elapse
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        processTestContext.increaseTime(Duration.ofDays(14).plusHours(1));

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElementsInOrder(
                    PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                        .then(n -> n.businessRuleTaskCheckCreditRating())
                        .then(n -> n.gatewayIsSolvent())
                        .onto(n -> n.subProcessConcludeContract())
                        .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, s ->
                            PathWalk.from(s.startEventCustomerEligible())
                                .then(n -> n.serviceTaskSendContract())
                                .then(n -> n.gatewayAwaitSignature())
                                .end(n -> n.eventSignatureDeadline()))
                        .interruptedBy(FlowNodes.SubProcessConcludeContract.INSTANCE, n -> n.eventContractNotSigned())
                        .then(n -> n.gatewayRejectionJoin())
                        .then(n -> n.serviceTaskSendRejection())
                        .end(n -> n.endEventApplicationRejected()).getIds())
            .hasTerminatedElements(FlowNodes.EndEventNotSigned.ELEMENT_ID);

        verify(sendContractUseCase).sendContract(eq(id), any());
        verify(rejectApplicationUseCase).reject(eq(id), any());
        // the 14-day jump also passes the 7-day reminder: its mail goes out unless the deadline interrupts it first
        verify(sendSignatureReminderUseCase, atMost(1)).sendSignatureReminder(eq(id), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("not solvent - the DMN routes the application straight to rejection")
    void notSolventTheDmnRoutesTheApplicationStraightToRejection() {
        // age below 18 cannot sign a leasing contract, so the DMN returns solvent = false
        ApplicationId id = submit(15, 3500.0);
        long instanceKey = awaitProcessInstance();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElementsInOrder(
                PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                    .then(n -> n.businessRuleTaskCheckCreditRating())
                    .then(n -> n.gatewayIsSolvent())
                    .then(n -> n.gatewayRejectionJoin())
                    .then(n -> n.serviceTaskSendRejection())
                    .end(n -> n.endEventApplicationRejected()).getIds());

        verify(rejectApplicationUseCase).reject(eq(id), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("reminder - an unsigned contract gets one reminder before the deadline rejects it")
    void reminderAnUnsignedContractGetsOneReminderBeforeTheDeadlineRejectsIt() {
        ApplicationId id = submit(35, 3500.0);
        long instanceKey = awaitProcessInstance();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        // park on the await-signature gateway, then let the 7-day reminder elapse
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        processTestContext.increaseTime(Duration.ofDays(7).plusHours(1));
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(FlowNodes.ServiceTaskSendReminderMail.ELEMENT_ID, FlowNodes.EndEventProspectReminded.ELEMENT_ID)
            .hasActiveElements(FlowNodes.GatewayAwaitSignature.ELEMENT_ID);

        // the 14-day signature deadline elapses as well
        processTestContext.increaseTime(Duration.ofDays(7));

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElementsInOrder(
                    PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                        .then(n -> n.businessRuleTaskCheckCreditRating())
                        .then(n -> n.gatewayIsSolvent())
                        .onto(n -> n.subProcessConcludeContract())
                        .interruptedBy(FlowNodes.SubProcessConcludeContract.INSTANCE, n -> n.eventSignatureReminder())
                        .then(n -> n.serviceTaskSendReminderMail())
                        .end(n -> n.endEventProspectReminded()).getIds())
            .hasCompletedElements(FlowNodes.EndEventApplicationRejected.ELEMENT_ID);

        verify(sendContractUseCase).sendContract(eq(id), any());
        verify(sendSignatureReminderUseCase).sendSignatureReminder(eq(id), any());
        verify(rejectApplicationUseCase).reject(eq(id), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("abort - withdrawing the application compensates the completed steps")
    void abortWithdrawingTheApplicationCompensatesTheCompletedSteps() {
        when(requestOrderCancellationUseCase.requestCancellation(any())).thenReturn(false);

        ApplicationId id = submit(35, 3500.0);
        long instanceKey = awaitProcessInstance();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        // drive to the handover wait state (contract signed, bike ordered, insured)
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        inTransaction(() -> process.correlateContractSigned(id));
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID, FlowNodes.ServiceTaskOrderBike.ELEMENT_ID);

        // withdraw -> compensation. The cancelBikeOrder call activity runs in its own (child)
        // process instance and parks on its clarify-return task, so we look it up by element id only.
        inTransaction(() -> process.correlateApplicationWithdrawn(id));
        awaitUserTaskCreated(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID);
        inTransaction(() -> process.completeReturnClarification(id));

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(
                PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                    .then(n -> n.businessRuleTaskCheckCreditRating())
                    .then(n -> n.gatewayIsSolvent())
                    .onto(n -> n.subProcessConcludeContract())
                    .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, s ->
                        PathWalk.from(s.startEventCustomerEligible())
                            .then(n -> n.serviceTaskSendContract())
                            .then(n -> n.gatewayAwaitSignature())
                            .then(n -> n.eventContractSigned())
                            .end(n -> n.endEventContractValid()))
                    .then(n -> n.gatewayFork())
                    .then(n -> n.gatewayBikeSourceJoin())
                    .then(n -> n.serviceTaskOrderBike())
                    .then(n -> n.gatewayJoin())
                    .enter(FlowNodes.SubProcessApplicationWithdrawn.INSTANCE, s -> s.startEventApplicationWithdrawn())
                    .then(n -> n.eventReverseApplication())
                    .throwingCompensation(FlowNodes.EventCompensateContract.INSTANCE, n -> n.serviceTaskCancelContract())
                    .throwingCompensation(FlowNodes.EventCompensateInsurance.INSTANCE, n -> n.serviceTaskCancelPolicy())
                    .throwingCompensation(FlowNodes.EventCompensateOrder.INSTANCE, n -> n.callActivityCancelBikeOrder())
                    .then(n -> n.serviceTaskSendCancellationConfirmation())
                    .end(n -> n.endEventApplicationCancelled()).getDistinctIds());

        verify(sendContractUseCase).sendContract(eq(id), any());
        verify(issueInsurancePolicyUseCase).issuePolicy(eq(id), any());
        verify(orderBikeUseCase).orderBike(id, new BikeId("BIKE-TEST"));
        verify(cancelInsurancePolicyUseCase).cancelPolicy(eq(id), any());
        verify(cancelContractUseCase).cancelContract(eq(id), any());
        verify(requestOrderCancellationUseCase).requestCancellation(new OrderId("ORDER-1"));
        verify(bookCancellationCostsUseCase).bookCosts(eq(new OrderId("ORDER-1")), any());
        verify(sendCancellationConfirmationUseCase).sendCancellationConfirmation(eq(id), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("bike unavailable - clarifying an alternative re-orders and leasing becomes active")
    void bikeUnavailableClarifyingAnAlternativeReOrdersAndLeasingBecomesActive() {
        // the first order finds nothing -> parks on the clarify-alternative user task
        Submission submission = submitUntilBikeUnavailable();
        ApplicationId id = submission.id();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(submission.instanceKey());
        acceptAlternative();
        CamundaAssert.assertThatProcessInstance(instance)
            .hasVariable(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.getValue(), "BIKE-ALT");

        // re-order succeeds -> join -> handover -> withdrawal period
        inTransaction(() -> process.correlateHandoverReported(id));
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.EventHandoverReported.ELEMENT_ID);
        processTestContext.increaseTime(Duration.ofDays(14).plusHours(1));

        // the first order is left through the error boundary event, so it is terminated, not completed
        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
            .hasTerminatedElement(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, 1)
            .hasCompletedElement(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, 1)
            .hasCompletedElementsInOrder(
                    PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                        .then(n -> n.businessRuleTaskCheckCreditRating())
                        .then(n -> n.gatewayIsSolvent())
                        .onto(n -> n.subProcessConcludeContract())
                        .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, s ->
                            PathWalk.from(s.startEventCustomerEligible())
                                .then(n -> n.serviceTaskSendContract())
                                .then(n -> n.gatewayAwaitSignature())
                                .then(n -> n.eventContractSigned())
                                .end(n -> n.endEventContractValid()))
                        .then(n -> n.gatewayFork())
                        .then(n -> n.gatewayBikeSourceJoin())
                        .interruptedBy(FlowNodes.ServiceTaskOrderBike.INSTANCE, n -> n.eventBikeUnavailable())
                        .then(n -> n.userTaskClarifyAlternative())
                        .then(n -> n.gatewayAlternativeFound())
                        .then(n -> n.gatewayBikeSourceJoin())
                        .then(n -> n.serviceTaskOrderBike())
                        .then(n -> n.gatewayJoin())
                        .then(n -> n.eventHandoverReported())
                        .then(n -> n.eventWithdrawalPeriodElapsed())
                        .then(n -> n.serviceTaskActivateLeasing())
                        .end(n -> n.endEventLeasingActive()).getIds());

        verify(sendContractUseCase).sendContract(eq(id), any());
        verify(issueInsurancePolicyUseCase).issuePolicy(eq(id), any());
        verify(orderBikeUseCase).orderBike(id, new BikeId("BIKE-TEST"));
        verify(orderBikeUseCase).orderBike(id, new BikeId("BIKE-ALT"));
        verify(activateLeasingUseCase).activate(eq(id), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("bike unavailable - declining the alternative reverses contract and policy without cancelling an order")
    void bikeUnavailableDecliningTheAlternativeReversesContractAndPolicyWithoutCancellingAnOrder() {
        Submission submission = submitUntilBikeUnavailable();
        ApplicationId id = submission.id();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(submission.instanceKey());

        processTestContext.completeUserTask(
            FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID,
            Map.of(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.getValue(), false));

        // compensation -> cancellation confirmation -> end cancelled; the failed order registered no compensation
        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(
                    PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                        .then(n -> n.businessRuleTaskCheckCreditRating())
                        .then(n -> n.gatewayIsSolvent())
                        .onto(n -> n.subProcessConcludeContract())
                        .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, s ->
                            PathWalk.from(s.startEventCustomerEligible())
                                .then(n -> n.serviceTaskSendContract())
                                .then(n -> n.gatewayAwaitSignature())
                                .then(n -> n.eventContractSigned())
                                .end(n -> n.endEventContractValid()))
                        .then(n -> n.gatewayFork())
                        .then(n -> n.gatewayBikeSourceJoin())
                        .interruptedBy(FlowNodes.ServiceTaskOrderBike.INSTANCE, n -> n.eventBikeUnavailable())
                        .then(n -> n.userTaskClarifyAlternative())
                        .then(n -> n.gatewayAlternativeFound())
                        .then(n -> n.eventTriggerReversal())
                        .throwingCompensation(FlowNodes.EventCompensateContract.INSTANCE, n -> n.serviceTaskCancelContract())
                        .throwingCompensation(FlowNodes.EventCompensateInsurance.INSTANCE, n -> n.serviceTaskCancelPolicy())
                        .then(n -> n.serviceTaskConfirmContractCancellation())
                        .end(n -> n.endEventContractCancelled()).getDistinctIds())
            .hasNotActivatedElements(
                FlowNodes.EventCompensateOrder.ELEMENT_ID,
                FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID,
                FlowNodes.EndEventLeasingActive.ELEMENT_ID);
        assertThat(orderCancellationsOf(submission.instanceKey())).isZero();

        verify(sendContractUseCase).sendContract(eq(id), any());
        verify(issueInsurancePolicyUseCase).issuePolicy(eq(id), any());
        verify(orderBikeUseCase).orderBike(id, new BikeId("BIKE-TEST"));
        verify(cancelInsurancePolicyUseCase).cancelPolicy(eq(id), any());
        verify(cancelContractUseCase).cancelContract(eq(id), any());
        verify(sendCancellationConfirmationUseCase).sendCancellationConfirmation(eq(id), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("abort while clarifying an alternative - compensates contract and policy without cancelling an order")
    void abortWhileClarifyingAnAlternativeCompensatesContractAndPolicyWithoutCancellingAnOrder() {
        Submission submission = submitUntilBikeUnavailable();
        ApplicationId id = submission.id();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(submission.instanceKey());

        inTransaction(() -> process.correlateApplicationWithdrawn(id));

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(
                    PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                        .then(n -> n.businessRuleTaskCheckCreditRating())
                        .then(n -> n.gatewayIsSolvent())
                        .onto(n -> n.subProcessConcludeContract())
                        .inside(FlowNodes.SubProcessConcludeContract.INSTANCE, s ->
                            PathWalk.from(s.startEventCustomerEligible())
                                .then(n -> n.serviceTaskSendContract())
                                .then(n -> n.gatewayAwaitSignature())
                                .then(n -> n.eventContractSigned())
                                .end(n -> n.endEventContractValid()))
                        .then(n -> n.gatewayFork())
                        .then(n -> n.gatewayBikeSourceJoin())
                        .interruptedBy(FlowNodes.ServiceTaskOrderBike.INSTANCE, n -> n.eventBikeUnavailable())
                        .enter(FlowNodes.SubProcessApplicationWithdrawn.INSTANCE, s -> s.startEventApplicationWithdrawn())
                        .then(n -> n.eventReverseApplication())
                        .throwingCompensation(FlowNodes.EventCompensateContract.INSTANCE, n -> n.serviceTaskCancelContract())
                        .throwingCompensation(FlowNodes.EventCompensateInsurance.INSTANCE, n -> n.serviceTaskCancelPolicy())
                        .then(n -> n.serviceTaskSendCancellationConfirmation())
                        .end(n -> n.endEventApplicationCancelled()).getDistinctIds())
            .hasNotActivatedElements(
                FlowNodes.EventCompensateOrder.ELEMENT_ID,
                FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID);
        assertThat(orderCancellationsOf(submission.instanceKey())).isZero();

        verify(sendContractUseCase).sendContract(eq(id), any());
        verify(issueInsurancePolicyUseCase).issuePolicy(eq(id), any());
        verify(orderBikeUseCase).orderBike(id, new BikeId("BIKE-TEST"));
        verify(cancelInsurancePolicyUseCase).cancelPolicy(eq(id), any());
        verify(cancelContractUseCase).cancelContract(eq(id), any());
        verify(sendCancellationConfirmationUseCase).sendCancellationConfirmation(eq(id), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("abort after an accepted alternative - cancels the one placed order exactly once")
    void abortAfterAnAcceptedAlternativeCancelsTheOnePlacedOrderExactlyOnce() {
        when(requestOrderCancellationUseCase.requestCancellation(any())).thenReturn(true);

        Submission submission = submitUntilBikeUnavailable();
        ApplicationId id = submission.id();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(submission.instanceKey());

        // the re-order succeeds -> handover wait state
        acceptAlternative();
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID);

        // the dealer cancels the order -> order reversed without a return to clarify
        inTransaction(() -> process.correlateApplicationWithdrawn(id));

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(FlowNodes.EndEventApplicationCancelled.ELEMENT_ID)
            .hasCompletedElement(FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID, 1);
        CamundaAssert.assertThatProcessInstance(ProcessInstanceSelectors.byParentProcessInstanceKey(submission.instanceKey()))
            .hasCompletedElements(CancelBikeOrderProcessApi.FlowNodes.EndEventOrderReversed.ELEMENT_ID)
            .hasNotActivatedElements(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID);
        assertThat(orderCancellationsOf(submission.instanceKey())).isEqualTo(1);

        verify(sendContractUseCase).sendContract(eq(id), any());
        verify(issueInsurancePolicyUseCase).issuePolicy(eq(id), any());
        verify(orderBikeUseCase).orderBike(id, new BikeId("BIKE-TEST"));
        verify(orderBikeUseCase).orderBike(id, new BikeId("BIKE-ALT"));
        verify(cancelInsurancePolicyUseCase).cancelPolicy(eq(id), any());
        verify(cancelContractUseCase).cancelContract(eq(id), any());
        verify(requestOrderCancellationUseCase).requestCancellation(new OrderId("ORDER-2"));
        verify(sendCancellationConfirmationUseCase).sendCancellationConfirmation(eq(id), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("bike unavailable - the inbox lists the case and the process adapter completes its task")
    void bikeUnavailableTheInboxListsTheCaseAndTheProcessAdapterCompletesItsTask() {
        Submission submission = submitUntilBikeUnavailable();
        ApplicationId id = submission.id();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(submission.instanceKey());

        // the open clarification task shows up in the inbox
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(openClarifications()).contains(id));

        inTransaction(() -> process.completeAlternativeClarification(id, true, new BikeId("BIKE-ALT")));

        CamundaAssert.assertThatProcessInstance(instance)
            .hasVariable(FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.getValue(), "BIKE-ALT");
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElement(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, 1);

        // and the task is completed, so the case disappears from the inbox
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(openClarifications()).doesNotContain(id));

        verify(sendContractUseCase).sendContract(eq(id), any());
        verify(issueInsurancePolicyUseCase).issuePolicy(eq(id), any());
        verify(orderBikeUseCase).orderBike(id, new BikeId("BIKE-TEST"));
        verify(orderBikeUseCase).orderBike(id, new BikeId("BIKE-ALT"));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("dealer outage - the order counts down its retries and raises an incident")
    void dealerOutageTheOrderCountsDownItsRetriesAndRaisesAnIncident() {
        when(orderBikeUseCase.orderBike(any(), any())).thenThrow(new IllegalStateException("dealer down"));

        ApplicationId id = submit(35, 3500.0);
        long instanceKey = awaitProcessInstance();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        inTransaction(() -> process.correlateContractSigned(id));

        // the worker fails the job with a 10s backoff per retry, so the incident takes about 20s
        Awaitility.await()
            .atMost(Duration.ofSeconds(60))
            .pollInSameThread()
            .pollInterval(Duration.ofSeconds(1))
            .untilAsserted(() -> CamundaAssert.assertThatProcessInstance(instance).hasActiveIncidents());

        verify(sendContractUseCase).sendContract(eq(id), any());
        verify(issueInsurancePolicyUseCase).issuePolicy(eq(id), any());
        verify(orderBikeUseCase, times(3)).orderBike(id, new BikeId("BIKE-TEST"));
        verifyNoMoreInteractions(useCases());
    }

    private List<ApplicationId> openClarifications() {
        return inbox.findOpenClarifications().stream().map(TaskInboxPort.OpenClarification::applicationId).toList();
    }

    private record Submission(ApplicationId id, long instanceKey) {
    }

    /** Drives a signed, insured application to the clarify-alternative task: the dealer has no bike. */
    private Submission submitUntilBikeUnavailable() {
        when(orderBikeUseCase.orderBike(any(), any()))
            .thenReturn(new Response.Unavailable())
            .thenReturn(new Response.Ordered(new OrderId("ORDER-2")));

        ApplicationId id = submit(35, 3500.0);
        long instanceKey = awaitProcessInstance();
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        inTransaction(() -> process.correlateContractSigned(id));
        CamundaAssert.assertThatProcessInstance(instance)
            .hasCompletedElements(FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID, FlowNodes.EventBikeUnavailable.ELEMENT_ID);
        awaitUserTaskCreated(FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID, instanceKey);
        return new Submission(id, instanceKey);
    }

    private void acceptAlternative() {
        processTestContext.completeUserTask(
            FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID,
            Map.of(
                FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.getValue(), true,
                FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.getValue(), "BIKE-ALT"));
    }

    private int orderCancellationsOf(long processInstanceKey) {
        return camundaClient.newProcessInstanceSearchRequest()
            .filter(filter -> filter
                .processDefinitionId(CancelBikeOrderProcessApi.PROCESS_ID.getValue())
                .parentProcessInstanceKey(processInstanceKey))
            .send()
            .join()
            .items()
            .size();
    }

    private ApplicationId submit(int age, double income) {
        LeasingApplication application =
            LeasingApplication.receive(
                ApplicationId.newId(),
                new CustomerName("Test Customer"),
                new Email("test@example.com"),
                age,
                income,
                new BikeId("BIKE-TEST"),
                LocalDateTime.now());
        inTransaction(() -> process.submitRequest(application));
        return application.id();
    }

    private long awaitProcessInstance() {
        AtomicLong instanceKey = new AtomicLong(0L);
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> {
                List<ProcessInstance> instances = camundaClient.newProcessInstanceSearchRequest()
                    .filter(filter -> filter.processDefinitionId(BikeLeasingProcessProcessApi.PROCESS_ID.getValue()))
                    .send()
                    .join()
                    .items();
                assert !instances.isEmpty() : "no bike-leasing process instance was started";
                instanceKey.set(instances.getFirst().getProcessInstanceKey());
            });
        return instanceKey.get();
    }

    private void awaitUserTaskCreated(String elementId) {
        awaitUserTaskCreated(elementId, null);
    }

    private void awaitUserTaskCreated(String elementId, Long processInstanceKey) {
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> {
                List<UserTask> tasks = camundaClient.newUserTaskSearchRequest()
                    .filter(filter -> {
                        filter.elementId(elementId);
                        if (processInstanceKey != null) {
                            filter.processInstanceKey(processInstanceKey);
                        }
                    })
                    .send()
                    .join()
                    .items();
                assert !tasks.isEmpty() : "user task '" + elementId + "' was not created";
            });
    }

    /** The adapter stores its commands in the outbox, which needs a transaction; they reach Zeebe after the commit. */
    private void inTransaction(Runnable command) {
        transactions.executeWithoutResult(status -> command.run());
    }

}
