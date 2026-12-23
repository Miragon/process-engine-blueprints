package io.miragon.blueprint.adapter.process;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.camunda.client.CamundaClient;
import io.camunda.process.test.api.CamundaAssert;
import io.camunda.process.test.api.CamundaProcessTestContext;
import io.camunda.process.test.api.CamundaSpringProcessTest;
import io.camunda.process.test.api.assertions.ProcessInstanceSelector;
import io.camunda.process.test.api.assertions.ProcessInstanceSelectors;
import io.miragon.blueprint.adapter.outbound.workflow.LeasingProcessAdapter;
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
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ContractId;
import io.miragon.blueprint.domain.leasing.CustomerName;
import io.miragon.blueprint.domain.leasing.Email;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.leasing.LeasingStatus;
import io.miragon.bpmn.runtime.path.PathWalk;
import io.miragon.common.test.cluster.CamundaClusterTest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Process test for the MiraVelo Bike-Leasing process on a real (in-container) Camunda 8 cluster.
 * {@link CamundaClusterTest} starts the cluster before the context; VanillaBP deploys the models to it and binds the
 * {@code @WorkflowTask} methods, {@code @CamundaSpringProcessTest} reads and asserts on the same cluster, and the use
 * cases are mocked so we assert the <em>process</em> behaviour together with what VanillaBP persists on the workflow
 * aggregate. Because Zeebe drives itself asynchronously, {@code CamundaAssert} (which polls until a timeout) doubles as
 * the synchronisation mechanism: asserting a wait-state element has completed is how we wait for it.
 * Timers are advanced with {@code processTestContext.increaseTime} and messages and the user tasks go
 * through the real process adapter, inside a transaction like the application services provide.
 * Every call to the engine leaves through VanillaBP's outbox, so it reaches the cluster a moment after the commit, and the
 * cluster keeps its data between the tests of a class: a test finds its instance by the application id it submitted,
 * never as "the" instance of the process.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@CamundaSpringProcessTest
@ActiveProfiles("test")
class BikeLeasingProcessTest extends CamundaClusterTest {

    @Autowired
    private CamundaClient camundaClient;

    private ClusterSearch cluster;

    @Autowired
    private CamundaProcessTestContext processTestContext;

    @Autowired
    private LeasingProcessAdapter process;

    @Autowired
    private LeasingApplicationJpaRepository aggregates;

    @Autowired
    private TransactionTemplate transaction;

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
        cluster = new ClusterSearch(camundaClient);
        when(sendContractUseCase.sendContract(any()))
                .thenAnswer(call -> application(call.getArgument(0)).withContract(new ContractId("CONTRACT-1")));
        when(orderBikeUseCase.orderBike(any()))
                .thenAnswer(call -> new Response.Ordered(application(call.getArgument(0)).documentOrder(new OrderId("ORDER-1"))));
        when(activateLeasingUseCase.activate(any()))
                .thenAnswer(call -> application(call.getArgument(0)).activate());
        when(rejectApplicationUseCase.reject(any()))
                .thenAnswer(call -> application(call.getArgument(0)).reject());
        when(sendCancellationConfirmationUseCase.sendCancellationConfirmation(any()))
                .thenAnswer(call -> application(call.getArgument(0)).cancel());
    }

    @Test
    void happyPathContractSignedBikeAvailableLeasingBecomesActive() {
        ApplicationId id = submit(35, 3500.0);
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        // wait until the contract was sent and the process parks on the await-signature gateway
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        assertThat(aggregateOf(id).getContractId()).isEqualTo("CONTRACT-1");
        inTransaction(() -> process.correlateContractSigned(id));

        // the fork runs insurance + bike order, then joins and parks on the handover message
        awaitPolicyIssuedAndBikeOrdered(instance);
        reportHandoverAndLetWithdrawalPeriodElapse(id, instance);

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElementsInOrder(
                        PathWalk.from(FlowNodes.startEventLeasingRequestReceived())
                                .then(next -> next.businessRuleTaskCheckCreditRating())
                                .then(next -> next.gatewayIsSolvent())
                                .onto(next -> next.subProcessConcludeContract())
                                .inside(
                                        FlowNodes.subProcessConcludeContract(),
                                        start -> PathWalk.from(start.startEventCustomerEligible())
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
                                .end(next -> next.endEventLeasingActive())
                                .getIds())
                .hasCompletedElementsInOrder(
                        PathWalk.from(FlowNodes.startEventLeasingRequestReceived())
                                .then(next -> next.businessRuleTaskCheckCreditRating())
                                .then(next -> next.gatewayIsSolvent())
                                .onto(next -> next.subProcessConcludeContract())
                                .inside(
                                        FlowNodes.subProcessConcludeContract(),
                                        start -> PathWalk.from(start.startEventCustomerEligible())
                                                .then(next -> next.serviceTaskSendContract())
                                                .then(next -> next.gatewayAwaitSignature())
                                                .then(next -> next.eventContractSigned())
                                                .end(next -> next.endEventContractValid()))
                                .then(next -> next.gatewayFork())
                                .then(next -> next.gatewayBikeSourceJoin())
                                .then(next -> next.serviceTaskOrderBike())
                                .then(next -> next.gatewayJoin())
                                .getIds())
                .hasNotActivatedElements(FlowNodes.EventBikeUnavailable.ELEMENT_ID);

        // the workflow aggregate, reloaded from the database, carries everything the tasks changed
        LeasingApplicationAggregate aggregate = aggregateOf(id);
        assertThat(aggregate.getStatus()).isEqualTo(LeasingStatus.ACTIVE);
        assertThat(aggregate.getOrderId()).isEqualTo("ORDER-1");
        assertThat(aggregate.getContractId()).isEqualTo("CONTRACT-1");

        verify(sendContractUseCase).sendContract(argThat(application -> application.id().equals(id)));
        verify(issueInsurancePolicyUseCase).issuePolicy(id);
        verify(orderBikeUseCase).orderBike(argThat(application -> application.id().equals(id)));
        verify(activateLeasingUseCase).activate(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    void theEngineOnlyEverSeesTheRoutingValuesTheWorkflowAggregateReleases() {
        ApplicationId id = submit(35, 3500.0);
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        inTransaction(() -> process.correlateContractSigned(id));
        awaitPolicyIssuedAndBikeOrdered(instance);

        // the id, the four values @SyncWithBPMS names on the aggregate, and what the DMN added: no name, e-mail, bike,
        // order, contract or status
        List<Map.Entry<String, String>> variables = cluster.awaitVariable(instanceKey, "solvent", "true");
        assertThat(variables)
                .extracting(Map.Entry::getKey)
                .containsOnly(
                        "applicationId", "age", "monthlyNetIncome", "alternativeFound", "cancellationPossible", "solvent");
        assertThat(variables).contains(Map.entry("applicationId", "\"" + id.value() + "\""));

        verify(sendContractUseCase).sendContract(argThat(application -> application.id().equals(id)));
        verify(issueInsurancePolicyUseCase).issuePolicy(id);
        verify(orderBikeUseCase).orderBike(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    void escalationContractNotSignedInTimeIsEscalatedAndRejected() {
        ApplicationId id = submit(35, 3500.0);
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        // park on the await-signature gateway, then let the 14-day signature deadline elapse
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        processTestContext.increaseTime(Duration.ofDays(14).plusHours(1));

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElementsInOrder(
                        PathWalk.from(FlowNodes.startEventLeasingRequestReceived())
                                .then(next -> next.businessRuleTaskCheckCreditRating())
                                .then(next -> next.gatewayIsSolvent())
                                .onto(next -> next.subProcessConcludeContract())
                                .inside(
                                        FlowNodes.subProcessConcludeContract(),
                                        start -> PathWalk.from(start.startEventCustomerEligible())
                                                .then(next -> next.serviceTaskSendContract())
                                                .then(next -> next.gatewayAwaitSignature())
                                                .end(next -> next.eventSignatureDeadline()))
                                .interruptedBy(FlowNodes.subProcessConcludeContract(), next -> next.eventContractNotSigned())
                                .then(next -> next.gatewayRejectionJoin())
                                .then(next -> next.serviceTaskSendRejection())
                                .end(next -> next.endEventApplicationRejected())
                                .getIds())
                .hasTerminatedElements(
                        FlowNodes.EndEventNotSigned.ELEMENT_ID,
                        FlowNodes.SubProcessConcludeContract.ELEMENT_ID);
        assertThat(aggregateOf(id).getStatus()).isEqualTo(LeasingStatus.REJECTED);

        verify(sendContractUseCase).sendContract(argThat(application -> application.id().equals(id)));
        verify(rejectApplicationUseCase).reject(argThat(application -> application.id().equals(id)));
        // the 14-day jump also passes the 7-day reminder: its mail goes out unless the deadline interrupts it first
        verify(sendSignatureReminderUseCase, atMost(1))
                .sendSignatureReminder(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    void notSolventTheDmnRoutesTheApplicationStraightToRejection() {
        // age below 18 cannot sign a leasing contract, so the DMN returns solvent = false
        ApplicationId id = submit(15, 3500.0);
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElementsInOrder(
                PathWalk.from(FlowNodes.startEventLeasingRequestReceived())
                        .then(next -> next.businessRuleTaskCheckCreditRating())
                        .then(next -> next.gatewayIsSolvent())
                        .then(next -> next.gatewayRejectionJoin())
                        .then(next -> next.serviceTaskSendRejection())
                        .end(next -> next.endEventApplicationRejected())
                        .getIds());

        verify(rejectApplicationUseCase).reject(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    void reminderAnUnsignedContractGetsOneReminderBeforeTheDeadlineRejectsIt() {
        ApplicationId id = submit(35, 3500.0);
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        // park on the await-signature gateway, then let the 7-day reminder elapse
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        processTestContext.increaseTime(Duration.ofDays(7).plusHours(1));
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(
                        FlowNodes.ServiceTaskSendReminderMail.ELEMENT_ID,
                        FlowNodes.EndEventProspectReminded.ELEMENT_ID)
                .hasActiveElements(FlowNodes.GatewayAwaitSignature.ELEMENT_ID);

        // the 14-day signature deadline elapses as well
        processTestContext.increaseTime(Duration.ofDays(7));

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElementsInOrder(
                        PathWalk.from(FlowNodes.startEventLeasingRequestReceived())
                                .then(next -> next.businessRuleTaskCheckCreditRating())
                                .then(next -> next.gatewayIsSolvent())
                                .onto(next -> next.subProcessConcludeContract())
                                .interruptedBy(FlowNodes.subProcessConcludeContract(), next -> next.eventSignatureReminder())
                                .then(next -> next.serviceTaskSendReminderMail())
                                .end(next -> next.endEventProspectReminded())
                                .getIds())
                .hasCompletedElements(FlowNodes.EndEventApplicationRejected.ELEMENT_ID);

        verify(sendContractUseCase).sendContract(argThat(application -> application.id().equals(id)));
        verify(sendSignatureReminderUseCase).sendSignatureReminder(argThat(application -> application.id().equals(id)));
        verify(rejectApplicationUseCase).reject(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    void abortWithdrawingTheApplicationCompensatesTheCompletedSteps() {
        when(requestOrderCancellationUseCase.requestCancellation(any())).thenReturn(false);

        ApplicationId id = submit(35, 3500.0);
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        // drive to the handover wait state (contract signed, bike ordered, insured)
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        inTransaction(() -> process.correlateContractSigned(id));
        awaitPolicyIssuedAndBikeOrdered(instance);

        // withdraw -> compensation. The cancelBikeOrder call activity runs in its own (child)
        // process instance and parks on its clarify-return task.
        inTransaction(() -> process.correlateApplicationWithdrawn(id));
        cluster.awaitUserTaskCreated(
                CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID, cluster.awaitOrderCancellation(instanceKey));
        assertThat(aggregateOf(id).getClarifyReturnTaskId()).isNotNull();
        inTransaction(() -> process.completeReturnClarification(id));

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance).hasCompletedElements(
                PathWalk.from(FlowNodes.startEventLeasingRequestReceived())
                        .then(next -> next.businessRuleTaskCheckCreditRating())
                        .then(next -> next.gatewayIsSolvent())
                        .onto(next -> next.subProcessConcludeContract())
                        .inside(
                                FlowNodes.subProcessConcludeContract(),
                                start -> PathWalk.from(start.startEventCustomerEligible())
                                        .then(next -> next.serviceTaskSendContract())
                                        .then(next -> next.gatewayAwaitSignature())
                                        .then(next -> next.eventContractSigned())
                                        .end(next -> next.endEventContractValid()))
                        .then(next -> next.gatewayFork())
                        .then(next -> next.gatewayBikeSourceJoin())
                        .then(next -> next.serviceTaskOrderBike())
                        .then(next -> next.gatewayJoin())
                        .enter(FlowNodes.subProcessApplicationWithdrawn(), start -> start.startEventApplicationWithdrawn())
                        .then(next -> next.eventReverseApplication())
                        .throwingCompensation(
                                FlowNodes.eventCompensateContract(), next -> next.serviceTaskCancelContract())
                        .throwingCompensation(
                                FlowNodes.eventCompensateInsurance(), next -> next.serviceTaskCancelPolicy())
                        .throwingCompensation(
                                FlowNodes.eventCompensateOrder(), next -> next.callActivityCancelBikeOrder())
                        .then(next -> next.serviceTaskSendCancellationConfirmation())
                        .end(next -> next.endEventApplicationCancelled())
                        .getDistinctIds());

        // the tasks of the called process worked on the very same workflow aggregate
        LeasingApplicationAggregate aggregate = aggregateOf(id);
        assertThat(aggregate.getStatus()).isEqualTo(LeasingStatus.CANCELLED);
        assertThat(aggregate.getCancellationPossible()).isFalse();
        assertThat(aggregate.getClarifyReturnTaskId()).isNull();

        verify(sendContractUseCase).sendContract(argThat(application -> application.id().equals(id)));
        verify(issueInsurancePolicyUseCase).issuePolicy(id);
        verify(orderBikeUseCase).orderBike(argThat(application -> application.id().equals(id)));
        verify(cancelInsurancePolicyUseCase).cancelPolicy(id);
        verify(cancelContractUseCase).cancelContract(argThat(application -> application.id().equals(id)));
        verify(requestOrderCancellationUseCase).requestCancellation(new OrderId("ORDER-1"));
        verify(bookCancellationCostsUseCase).bookCosts(new OrderId("ORDER-1"));
        verify(sendCancellationConfirmationUseCase).sendCancellationConfirmation(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    void bikeUnavailableClarifyingAnAlternativeReOrdersAndLeasingBecomesActive() {
        // the first order finds nothing -> parks on the clarify-alternative user task, which
        // VanillaBP reports to the workflow aggregate
        ApplicationId id = submitUntilBikeUnavailable();
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);
        LeasingApplicationAggregate parked = aggregateOf(id);
        assertThat(parked.getClarifyAlternativeTaskId()).isNotNull();
        assertThat(parked.getClarificationRequestedAt()).isNotNull();
        assertThat(parked.getOrderId()).isNull();
        acceptAlternative(id);

        // re-order succeeds -> join -> handover -> withdrawal period
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID);
        reportHandoverAndLetWithdrawalPeriodElapse(id, instance);

        // the first order is left through the error boundary event, so it is terminated, not completed
        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
                .hasTerminatedElement(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, 1)
                .hasCompletedElement(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID, 1)
                .hasCompletedElementsInOrder(
                        PathWalk.from(FlowNodes.startEventLeasingRequestReceived())
                                .then(next -> next.businessRuleTaskCheckCreditRating())
                                .then(next -> next.gatewayIsSolvent())
                                .onto(next -> next.subProcessConcludeContract())
                                .inside(
                                        FlowNodes.subProcessConcludeContract(),
                                        start -> PathWalk.from(start.startEventCustomerEligible())
                                                .then(next -> next.serviceTaskSendContract())
                                                .then(next -> next.gatewayAwaitSignature())
                                                .then(next -> next.eventContractSigned())
                                                .end(next -> next.endEventContractValid()))
                                .then(next -> next.gatewayFork())
                                .then(next -> next.gatewayBikeSourceJoin())
                                .interruptedBy(FlowNodes.serviceTaskOrderBike(), next -> next.eventBikeUnavailable())
                                .then(next -> next.userTaskClarifyAlternative())
                                .then(next -> next.gatewayAlternativeFound())
                                .then(next -> next.gatewayBikeSourceJoin())
                                .then(next -> next.serviceTaskOrderBike())
                                .then(next -> next.gatewayJoin())
                                .then(next -> next.eventHandoverReported())
                                .then(next -> next.eventWithdrawalPeriodElapsed())
                                .then(next -> next.serviceTaskActivateLeasing())
                                .end(next -> next.endEventLeasingActive())
                                .getIds());

        // the clarification is closed on the reloaded workflow aggregate and the re-order is recorded
        LeasingApplicationAggregate aggregate = aggregateOf(id);
        assertThat(aggregate.getClarifyAlternativeTaskId()).isNull();
        assertThat(aggregate.getAlternativeFound()).isTrue();
        assertThat(aggregate.getOrderId()).isEqualTo("ORDER-2");
        assertThat(aggregate.getStatus()).isEqualTo(LeasingStatus.ACTIVE);

        verify(sendContractUseCase).sendContract(argThat(application -> application.id().equals(id)));
        verify(issueInsurancePolicyUseCase).issuePolicy(id);
        verify(activateLeasingUseCase).activate(argThat(application -> application.id().equals(id)));
        verify(orderBikeUseCase, times(2)).orderBike(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    void bikeUnavailableDecliningTheAlternativeReversesContractAndPolicyWithoutCancellingAnOrder() {
        ApplicationId id = submitUntilBikeUnavailable();
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        inTransaction(() -> process.completeAlternativeClarification(id, false));

        // compensation -> cancellation confirmation -> end cancelled; the failed order registered no compensation
        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(
                        PathWalk.from(FlowNodes.startEventLeasingRequestReceived())
                                .then(next -> next.businessRuleTaskCheckCreditRating())
                                .then(next -> next.gatewayIsSolvent())
                                .onto(next -> next.subProcessConcludeContract())
                                .inside(
                                        FlowNodes.subProcessConcludeContract(),
                                        start -> PathWalk.from(start.startEventCustomerEligible())
                                                .then(next -> next.serviceTaskSendContract())
                                                .then(next -> next.gatewayAwaitSignature())
                                                .then(next -> next.eventContractSigned())
                                                .end(next -> next.endEventContractValid()))
                                .then(next -> next.gatewayFork())
                                .then(next -> next.gatewayBikeSourceJoin())
                                .interruptedBy(FlowNodes.serviceTaskOrderBike(), next -> next.eventBikeUnavailable())
                                .then(next -> next.userTaskClarifyAlternative())
                                .then(next -> next.gatewayAlternativeFound())
                                .then(next -> next.eventTriggerReversal())
                                .throwingCompensation(
                                        FlowNodes.eventCompensateContract(), next -> next.serviceTaskCancelContract())
                                .throwingCompensation(
                                        FlowNodes.eventCompensateInsurance(), next -> next.serviceTaskCancelPolicy())
                                .then(next -> next.serviceTaskConfirmContractCancellation())
                                .end(next -> next.endEventContractCancelled())
                                .getDistinctIds())
                .hasNotActivatedElements(
                        FlowNodes.EventCompensateOrder.ELEMENT_ID,
                        FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID,
                        FlowNodes.EndEventLeasingActive.ELEMENT_ID);
        assertThat(cluster.orderCancellationsOf(instanceKey)).isZero();
        assertThat(cluster.incidentsOf(instanceKey)).isZero();

        // the declined path leaves the workflow aggregate in a terminal status without an order
        LeasingApplicationAggregate aggregate = aggregateOf(id);
        assertThat(aggregate.getStatus()).isEqualTo(LeasingStatus.CANCELLED);
        assertThat(aggregate.getAlternativeFound()).isFalse();
        assertThat(aggregate.getOrderId()).isNull();

        verify(sendContractUseCase).sendContract(argThat(application -> application.id().equals(id)));
        verify(issueInsurancePolicyUseCase).issuePolicy(id);
        verify(orderBikeUseCase).orderBike(argThat(application -> application.id().equals(id)));
        verify(cancelInsurancePolicyUseCase).cancelPolicy(id);
        verify(cancelContractUseCase).cancelContract(argThat(application -> application.id().equals(id)));
        verify(sendCancellationConfirmationUseCase).sendCancellationConfirmation(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    void abortWhileClarifyingAnAlternativeCompensatesContractAndPolicyWithoutCancellingAnOrder() {
        ApplicationId id = submitUntilBikeUnavailable();
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        inTransaction(() -> process.correlateApplicationWithdrawn(id));

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(
                        PathWalk.from(FlowNodes.startEventLeasingRequestReceived())
                                .then(next -> next.businessRuleTaskCheckCreditRating())
                                .then(next -> next.gatewayIsSolvent())
                                .onto(next -> next.subProcessConcludeContract())
                                .inside(
                                        FlowNodes.subProcessConcludeContract(),
                                        start -> PathWalk.from(start.startEventCustomerEligible())
                                                .then(next -> next.serviceTaskSendContract())
                                                .then(next -> next.gatewayAwaitSignature())
                                                .then(next -> next.eventContractSigned())
                                                .end(next -> next.endEventContractValid()))
                                .then(next -> next.gatewayFork())
                                .then(next -> next.gatewayBikeSourceJoin())
                                .interruptedBy(FlowNodes.serviceTaskOrderBike(), next -> next.eventBikeUnavailable())
                                .enter(FlowNodes.subProcessApplicationWithdrawn(), start -> start.startEventApplicationWithdrawn())
                                .then(next -> next.eventReverseApplication())
                                .throwingCompensation(
                                        FlowNodes.eventCompensateContract(), next -> next.serviceTaskCancelContract())
                                .throwingCompensation(
                                        FlowNodes.eventCompensateInsurance(), next -> next.serviceTaskCancelPolicy())
                                .then(next -> next.serviceTaskSendCancellationConfirmation())
                                .end(next -> next.endEventApplicationCancelled())
                                .getDistinctIds())
                .hasNotActivatedElements(
                        FlowNodes.EventCompensateOrder.ELEMENT_ID,
                        FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID);
        assertThat(cluster.orderCancellationsOf(instanceKey)).isZero();
        assertThat(cluster.incidentsOf(instanceKey)).isZero();
        assertThat(aggregateOf(id).getStatus()).isEqualTo(LeasingStatus.CANCELLED);

        verify(sendContractUseCase).sendContract(argThat(application -> application.id().equals(id)));
        verify(issueInsurancePolicyUseCase).issuePolicy(id);
        verify(orderBikeUseCase).orderBike(argThat(application -> application.id().equals(id)));
        verify(cancelInsurancePolicyUseCase).cancelPolicy(id);
        verify(cancelContractUseCase).cancelContract(argThat(application -> application.id().equals(id)));
        verify(sendCancellationConfirmationUseCase).sendCancellationConfirmation(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    void abortAfterAnAcceptedAlternativeCancelsTheOnePlacedOrderExactlyOnce() {
        when(requestOrderCancellationUseCase.requestCancellation(any())).thenReturn(true);

        ApplicationId id = submitUntilBikeUnavailable();
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        // the re-order succeeds -> handover wait state
        acceptAlternative(id);
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(FlowNodes.ServiceTaskOrderBike.ELEMENT_ID);

        // the dealer cancels the order -> order reversed without a return to clarify
        inTransaction(() -> process.correlateApplicationWithdrawn(id));

        CamundaAssert.assertThatProcessInstance(instance).isCompleted();
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(FlowNodes.EndEventApplicationCancelled.ELEMENT_ID)
                .hasCompletedElement(FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID, 1);
        CamundaAssert.assertThatProcessInstance(ProcessInstanceSelectors.byParentProcessInstanceKey(instanceKey))
                .hasCompletedElements(CancelBikeOrderProcessApi.FlowNodes.EndEventOrderReversed.ELEMENT_ID)
                .hasNotActivatedElements(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID);
        assertThat(cluster.orderCancellationsOf(instanceKey)).isEqualTo(1);
        assertThat(aggregateOf(id).getStatus()).isEqualTo(LeasingStatus.CANCELLED);

        verify(sendContractUseCase).sendContract(argThat(application -> application.id().equals(id)));
        verify(issueInsurancePolicyUseCase).issuePolicy(id);
        verify(cancelInsurancePolicyUseCase).cancelPolicy(id);
        verify(cancelContractUseCase).cancelContract(argThat(application -> application.id().equals(id)));
        verify(requestOrderCancellationUseCase).requestCancellation(new OrderId("ORDER-2"));
        verify(sendCancellationConfirmationUseCase).sendCancellationConfirmation(argThat(application -> application.id().equals(id)));
        verify(orderBikeUseCase, times(2)).orderBike(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    void dealerOutageTheOrderRetriesCountDownAndTheEngineRaisesAnIncident() {
        doThrow(new IllegalStateException("Bike dealer API unavailable")).when(orderBikeUseCase).orderBike(any());

        ApplicationId id = submit(35, 3500.0);
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        inTransaction(() -> process.correlateContractSigned(id));

        // each failed attempt costs one of the three retries modelled on the task; the engine clock is
        // pushed past the modelled 10s backoff so the countdown does not slow the test down
        Awaitility.await()
                .atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofMillis(500))
                .untilAsserted(() -> {
                    processTestContext.increaseTime(Duration.ofSeconds(10));
                    assertThat(camundaClient.newIncidentSearchRequest()
                            .filter(filter -> filter.processInstanceKey(instanceKey))
                            .send()
                            .join()
                            .items()).isNotEmpty();
                });

        CamundaAssert.assertThatProcessInstance(instance).isActive();
        assertThat(aggregateOf(id).getOrderId()).isNull();

        verify(sendContractUseCase).sendContract(argThat(application -> application.id().equals(id)));
        verify(issueInsurancePolicyUseCase).issuePolicy(id);
        verify(orderBikeUseCase, times(3)).orderBike(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(useCases());
    }

    /** Waits until the fork has issued the policy and ordered the bike: the process parks on the handover message. */
    private void awaitPolicyIssuedAndBikeOrdered(ProcessInstanceSelector instance) {
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(
                        FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID,
                        FlowNodes.ServiceTaskOrderBike.ELEMENT_ID);
    }

    /** Reports the handover and lets the 14-day withdrawal period elapse: the leasing becomes active. */
    private void reportHandoverAndLetWithdrawalPeriodElapse(ApplicationId id, ProcessInstanceSelector instance) {
        inTransaction(() -> process.correlateHandoverReported(id));
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(FlowNodes.EventHandoverReported.ELEMENT_ID);
        processTestContext.increaseTime(Duration.ofDays(14).plusHours(1));
    }

    /** Drives a signed, insured application to the clarify-alternative task: the dealer has no bike. */
    private ApplicationId submitUntilBikeUnavailable() {
        doReturn(new Response.Unavailable()).when(orderBikeUseCase).orderBike(any());

        ApplicationId id = submit(35, 3500.0);
        long instanceKey = cluster.awaitProcessInstance(id);
        ProcessInstanceSelector instance = ProcessInstanceSelectors.byKey(instanceKey);

        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(FlowNodes.ServiceTaskSendContract.ELEMENT_ID);
        inTransaction(() -> process.correlateContractSigned(id));
        CamundaAssert.assertThatProcessInstance(instance)
                .hasCompletedElements(
                        FlowNodes.ServiceTaskIssueInsurancePolicy.ELEMENT_ID,
                        FlowNodes.EventBikeUnavailable.ELEMENT_ID);
        cluster.awaitUserTaskCreated(FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID, instanceKey);
        return id;
    }

    /** The dealer has the alternative in stock, so the re-order after the clarification succeeds. */
    private void acceptAlternative(ApplicationId id) {
        doAnswer(call -> new Response.Ordered(application(call.getArgument(0)).documentOrder(new OrderId("ORDER-2"))))
                .when(orderBikeUseCase).orderBike(any());
        inTransaction(() -> process.completeAlternativeClarification(id, true));
    }

    private ApplicationId submit(int age, double income) {
        LeasingApplication application = new LeasingApplication(
                ApplicationId.newId(),
                new CustomerName("Test Customer"),
                new Email("test@example.com"),
                age,
                income,
                new BikeId("BIKE-TEST"),
                LeasingStatus.RECEIVED,
                LocalDateTime.now(),
                null,
                null);
        inTransaction(() -> process.submitRequest(application));
        return application.id();
    }

    private void inTransaction(Runnable action) {
        transaction.executeWithoutResult(status -> action.run());
    }

    private LeasingApplicationAggregate aggregateOf(ApplicationId id) {
        return aggregates.findById(id.value().toString()).orElseThrow();
    }

    private static LeasingApplication application(Object argument) {
        return (LeasingApplication) argument;
    }
}
