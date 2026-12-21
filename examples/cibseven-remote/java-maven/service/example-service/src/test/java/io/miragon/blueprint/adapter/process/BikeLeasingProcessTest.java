package io.miragon.blueprint.adapter.process;

import static org.cibseven.bpm.engine.test.assertions.bpmn.BpmnAwareTests.assertThat;
import static org.cibseven.bpm.engine.test.assertions.bpmn.BpmnAwareTests.init;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import io.miragon.blueprint.adapter.inbound.cibseven.ActivateLeasingWorker;
import io.miragon.blueprint.adapter.inbound.cibseven.BookCostsWorker;
import io.miragon.blueprint.adapter.inbound.cibseven.CancelContractWorker;
import io.miragon.blueprint.adapter.inbound.cibseven.CancelPolicyWorker;
import io.miragon.blueprint.adapter.inbound.cibseven.IssueInsurancePolicyWorker;
import io.miragon.blueprint.adapter.inbound.cibseven.OrderBikeWorker;
import io.miragon.blueprint.adapter.inbound.cibseven.RequestCancellationWorker;
import io.miragon.blueprint.adapter.inbound.cibseven.SendCancellationConfirmationWorker;
import io.miragon.blueprint.adapter.inbound.cibseven.SendContractWorker;
import io.miragon.blueprint.adapter.inbound.cibseven.SendRejectionWorker;
import io.miragon.blueprint.adapter.inbound.cibseven.SendReminderMailWorker;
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
import io.miragon.blueprint.domain.bike.OrderId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.bpmn.runtime.path.PathWalk;
import org.assertj.core.api.Assertions;
import org.cibseven.bpm.engine.ProcessEngine;
import org.cibseven.bpm.engine.delegate.ExecutionListener;
import org.cibseven.bpm.engine.delegate.TaskListener;
import org.cibseven.bpm.engine.externaltask.ExternalTask;
import org.cibseven.bpm.engine.runtime.ProcessInstance;
import org.cibseven.bpm.engine.test.Deployment;
import org.cibseven.bpm.engine.test.mock.MockExpressionManager;
import org.cibseven.bpm.engine.test.mock.Mocks;
import org.cibseven.community.process_test_coverage.engine.platform7.ProcessCoverageInMemProcessEngineConfiguration;
import org.cibseven.community.process_test_coverage.junit5.platform7.ProcessEngineCoverageExtension;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Process-model behaviour test for the {@code bike-leasing} model — it lives with the <b>process owner</b>
 * (this service), which also owns and deploys the model. Because the worker embeds no engine, the test
 * runs a <b>standalone in-memory engine</b> that records process test coverage, and deploys the model
 * from this service's own resources for each test.
 *
 * <p>The service tasks are <b>external tasks</b>, and this service's <b>real workers</b> handle them: the test
 * hands each waiting task by topic to its worker via {@link ExternalTaskWorkers#handle(String)}, without the
 * HTTP transport, and mocks only the use cases behind the workers. User tasks, messages and timers are
 * released explicitly through {@link BikeLeasingProcessDriver}; after each step the process follows its async
 * continuations until it waits again, as the job executor does in production ({@link TestJobExecutor}), so a
 * scenario lists only what happens from outside. It therefore verifies the topology (routing, gateways,
 * compensation, the event sub-process, the DMN and the timers) together with the glue code: the variables
 * each worker reads, the output it returns and the BPMN error it raises.
 */
@Deployment(resources = {"bpmn/bike-leasing.bpmn", "bpmn/cancel-bike-order.bpmn", "dmn/check-credit-rating.dmn"})
class BikeLeasingProcessTest {

    private ProcessEngine engine;

    private BikeLeasingProcessDriver driver;

    private ExternalTaskWorkers workers;

    private final SendContractUseCase sendContract = mock(SendContractUseCase.class);
    private final SendSignatureReminderUseCase sendReminder = mock(SendSignatureReminderUseCase.class);
    private final RejectApplicationUseCase reject = mock(RejectApplicationUseCase.class);
    private final IssueInsurancePolicyUseCase issuePolicy = mock(IssueInsurancePolicyUseCase.class);
    private final OrderBikeUseCase orderBike = mock(OrderBikeUseCase.class);
    private final ActivateLeasingUseCase activateLeasing = mock(ActivateLeasingUseCase.class);
    private final CancelInsurancePolicyUseCase cancelPolicy = mock(CancelInsurancePolicyUseCase.class);
    private final CancelContractUseCase cancelContract = mock(CancelContractUseCase.class);
    private final SendCancellationConfirmationUseCase sendCancellationConfirmation =
            mock(SendCancellationConfirmationUseCase.class);
    private final RequestOrderCancellationUseCase requestCancellation = mock(RequestOrderCancellationUseCase.class);
    private final BookCancellationCostsUseCase bookCosts = mock(BookCancellationCostsUseCase.class);

    @RegisterExtension
    static final ProcessEngineCoverageExtension COVERAGE = ProcessEngineCoverageExtension.builder(coverageEngineConfiguration()).build();

    private static ProcessCoverageInMemProcessEngineConfiguration coverageEngineConfiguration() {
        ProcessCoverageInMemProcessEngineConfiguration configuration = new ProcessCoverageInMemProcessEngineConfiguration();
        configuration.setJdbcUrl("jdbc:h2:mem:bikeleasing-process;DB_CLOSE_DELAY=1000");
        configuration.setExpressionManager(new MockExpressionManager());
        return configuration;
    }

    @BeforeEach
    void setUp() {
        // The job executor stays off by default; the TestJobExecutor runs the async continuations in the test thread.
        // The model references two listeners by expression (`#{bikeOrderAuditListener}`,
        // `#{clarifyAlternativeTaskListener}`) whose real beans live in the `engine-service` — listeners
        // run inside the engine and have no external-task equivalent, so they cannot be worker beans.
        // The standalone test engine has no Spring context, so a `MockExpressionManager` + `Mocks`
        // registers no-op stand-ins under those bean names, letting the topology test resolve (and thus
        // verify) the `delegateExpression`s without pulling in the engine module.
        engine = COVERAGE.getProcessEngine();

        Mocks.register("bikeOrderAuditListener", (ExecutionListener) execution -> {
            /* stand-in: real bean in engine-service */
        });
        Mocks.register("clarifyAlternativeTaskListener", (TaskListener) delegateTask -> {
            /* stand-in: real bean in engine-service */
        });

        init(engine);
        driver = new BikeLeasingProcessDriver(engine);

        doReturn(new OrderBikeUseCase.Response.Ordered(new OrderId("ORDER-1"))).when(orderBike).orderBike(any(), any());
        workers = new ExternalTaskWorkers(engine, List.of(
                new SendContractWorker(sendContract),
                new SendReminderMailWorker(sendReminder),
                new SendRejectionWorker(reject),
                new IssueInsurancePolicyWorker(issuePolicy),
                new OrderBikeWorker(orderBike),
                new ActivateLeasingWorker(activateLeasing),
                new CancelPolicyWorker(cancelPolicy),
                new CancelContractWorker(cancelContract),
                new SendCancellationConfirmationWorker(sendCancellationConfirmation),
                new RequestCancellationWorker(requestCancellation),
                new BookCostsWorker(bookCosts)));
    }

    @AfterEach
    void tearDown() {
        Mocks.reset();
    }

    @Test
    @DisplayName("happy path - contract signed, bike available, leasing becomes active")
    void happyPathContractSignedBikeAvailableLeasingBecomesActive() {
        // given
        String businessKey = submitUntilBikeOrder(); // signed and insured: the bike order waits for its worker
        ProcessInstance instance = driver.findInstance(businessKey);
        ApplicationId application = ApplicationId.of(businessKey);

        // when
        workers.handle(ServiceTasks.BIKE_LEASING_ORDER_BIKE); // -> handover wait state
        reportHandoverAndActivate(businessKey); // -> end

        // then
        assertThat(instance)
                .isEnded()
                .hasPassedInOrder(PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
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
                        .end(next -> next.endEventLeasingActive())
                        .getIds())
                .hasPassedInOrder(PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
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
                        .getIds())
                .hasNotPassed(
                        FlowNodes.EventBikeUnavailable.ELEMENT_ID,
                        FlowNodes.EndEventApplicationRejected.ELEMENT_ID,
                        FlowNodes.EndEventApplicationCancelled.ELEMENT_ID,
                        FlowNodes.EndEventContractCancelled.ELEMENT_ID);

        verify(sendContract).sendContract(eq(application), any());
        verify(issuePolicy).issuePolicy(eq(application), any());
        verify(orderBike).orderBike(application, new BikeId("BIKE-TEST"));
        verify(activateLeasing).activate(eq(application), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("escalation - contract not signed in time is escalated and rejected")
    void escalationContractNotSignedInTimeIsEscalatedAndRejected() {
        // given
        String businessKey = submit(35, 3500.0);
        ProcessInstance instance = driver.findInstance(businessKey);
        ApplicationId application = ApplicationId.of(businessKey);

        // when
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CONTRACT); // -> signature wait state
        driver.fireTimer(FlowNodes.EventSignatureDeadline.INSTANCE); // deadline -> escalation -> boundary -> rejection
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_REJECTION); // -> end

        // then
        assertThat(instance)
                .isEnded()
                .hasPassedInOrder(PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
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
                        .end(next -> next.endEventApplicationRejected())
                        .getIds())
                .hasNotPassed(FlowNodes.EndEventLeasingActive.ELEMENT_ID);

        verify(sendContract).sendContract(eq(application), any());
        verify(reject).reject(eq(application), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("not solvent - the DMN routes the application straight to rejection")
    void notSolventTheDmnRoutesTheApplicationStraightToRejection() {
        // given
        // age below 18 cannot sign a leasing contract, so the DMN returns solvent = false
        String businessKey = submit(15, 3500.0);
        ProcessInstance instance = driver.findInstance(businessKey);
        ApplicationId application = ApplicationId.of(businessKey);

        // when
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_REJECTION); // -> end

        // then
        assertThat(instance)
                .isEnded()
                .hasPassedInOrder(PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                        .then(next -> next.businessRuleTaskCheckCreditRating())
                        .then(next -> next.gatewayIsSolvent())
                        .then(next -> next.gatewayRejectionJoin())
                        .then(next -> next.serviceTaskSendRejection())
                        .end(next -> next.endEventApplicationRejected())
                        .getIds())
                .hasNotPassed(
                        FlowNodes.SubProcessConcludeContract.ELEMENT_ID,
                        FlowNodes.EndEventLeasingActive.ELEMENT_ID);

        verify(reject).reject(eq(application), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("reminder - an unsigned contract gets one reminder before the deadline rejects it")
    void reminderAnUnsignedContractGetsOneReminderBeforeTheDeadlineRejectsIt() {
        // given
        String businessKey = submit(35, 3500.0);
        ProcessInstance instance = driver.findInstance(businessKey);
        ApplicationId application = ApplicationId.of(businessKey);

        // when
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CONTRACT); // -> signature wait state
        driver.fireTimer(FlowNodes.EventSignatureReminder.INSTANCE); // non-interrupting -> reminder mail
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_REMINDER_MAIL);
        driver.fireTimer(FlowNodes.EventSignatureDeadline.INSTANCE); // deadline -> escalation -> boundary -> rejection
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_REJECTION); // -> end

        // then
        assertThat(instance)
                .isEnded()
                .hasPassedInOrder(PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
                        .then(next -> next.businessRuleTaskCheckCreditRating())
                        .then(next -> next.gatewayIsSolvent())
                        .onto(next -> next.subProcessConcludeContract())
                        .interruptedBy(
                                FlowNodes.SubProcessConcludeContract.INSTANCE,
                                next -> next.eventSignatureReminder())
                        .then(next -> next.serviceTaskSendReminderMail())
                        .end(next -> next.endEventProspectReminded())
                        .getIds())
                .hasPassed(FlowNodes.EndEventApplicationRejected.ELEMENT_ID);

        verify(sendContract).sendContract(eq(application), any());
        verify(sendReminder).sendSignatureReminder(eq(application), any());
        verify(reject).reject(eq(application), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("abort - withdrawing the application compensates the completed steps")
    void abortWithdrawingTheApplicationCompensatesTheCompletedSteps() {
        // given
        String businessKey = submitUntilBikeOrder(); // signed and insured: the bike order waits for its worker
        ProcessInstance instance = driver.findInstance(businessKey);
        ApplicationId application = ApplicationId.of(businessKey);

        // when
        workers.handle(ServiceTasks.BIKE_LEASING_ORDER_BIKE); // -> handover wait state
        driver.correlateMessage(Messages.MIRAVELO_APPLICATION_WITHDRAWN, businessKey); // -> compensation
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_POLICY);
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_CONTRACT);
        // the dealer refuses to cancel the order
        dealerCanCancelOrder(false); // -> parks on the clarify-return task
        driver.completeUserTask(CancelBikeOrderProcessApi.FlowNodes.UserTaskClarifyReturn.ELEMENT_ID);
        workers.handle(ServiceTasks.BIKE_LEASING_BOOK_COSTS);
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CANCELLATION_CONFIRMATION); // -> end cancelled

        // then
        assertThat(instance)
                .isEnded()
                .hasPassed(PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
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
                        .enter(
                                FlowNodes.SubProcessApplicationWithdrawn.INSTANCE,
                                start -> start.startEventApplicationWithdrawn())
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
                        .end(next -> next.endEventApplicationCancelled())
                        .getDistinctIds())
                .hasNotPassed(FlowNodes.EndEventLeasingActive.ELEMENT_ID);

        verify(sendContract).sendContract(eq(application), any());
        verify(issuePolicy).issuePolicy(eq(application), any());
        verify(orderBike).orderBike(application, new BikeId("BIKE-TEST"));
        verify(cancelPolicy).cancelPolicy(eq(application), any());
        verify(cancelContract).cancelContract(eq(application), any());
        verify(requestCancellation).requestCancellation(new OrderId("ORDER-1"));
        verify(bookCosts).bookCosts(eq(new OrderId("ORDER-1")), any());
        verify(sendCancellationConfirmation).sendCancellationConfirmation(eq(application), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("bike unavailable - clarifying an alternative re-orders and leasing becomes active")
    void bikeUnavailableClarifyingAnAlternativeReOrdersAndLeasingBecomesActive() {
        // given
        String businessKey = submitUntilBikeOrder(); // signed and insured: the bike order waits for its worker
        ProcessInstance instance = driver.findInstance(businessKey);
        ApplicationId application = ApplicationId.of(businessKey);

        // when
        orderBikeWhileTheDealerHasNone(); // -> parks on the clarify-alternative task
        acceptAlternative();
        workers.handle(ServiceTasks.BIKE_LEASING_ORDER_BIKE); // the re-order succeeds
        reportHandoverAndActivate(businessKey); // -> end

        // then
        assertThat(instance)
                .isEnded()
                .hasPassedInOrder(PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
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
                        .interruptedBy(FlowNodes.ServiceTaskOrderBike.INSTANCE, next -> next.eventBikeUnavailable())
                        .then(next -> next.userTaskClarifyAlternative())
                        .then(next -> next.gatewayAlternativeFound())
                        .then(next -> next.gatewayBikeSourceJoin())
                        .then(next -> next.serviceTaskOrderBike())
                        .then(next -> next.gatewayJoin())
                        .then(next -> next.eventHandoverReported())
                        .then(next -> next.eventWithdrawalPeriodElapsed())
                        .then(next -> next.serviceTaskActivateLeasing())
                        .end(next -> next.endEventLeasingActive())
                        .getIds())
                .hasNotPassed(
                        FlowNodes.EndEventContractCancelled.ELEMENT_ID,
                        FlowNodes.EndEventApplicationRejected.ELEMENT_ID);

        verify(sendContract).sendContract(eq(application), any());
        verify(issuePolicy).issuePolicy(eq(application), any());
        verify(orderBike).orderBike(application, new BikeId("BIKE-TEST"));
        verify(orderBike).orderBike(application, new BikeId("BIKE-ALT"));
        verify(activateLeasing).activate(eq(application), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("operation id - a redelivered external task keeps its activity instance, a new execution gets a new one")
    void operationIdARedeliveredExternalTaskKeepsItsActivityInstanceANewExecutionGetsANewOne() {
        // given: the order of the bike is waiting for a worker
        String businessKey = submitUntilBikeOrder();
        ApplicationId application = ApplicationId.of(businessKey);

        // when: a worker locks the order and its lock expires, then the order fails and is re-ordered
        ExternalTask delivered = lockExternalTaskOnce(ServiceTasks.BIKE_LEASING_ORDER_BIKE);
        ExternalTask redelivered = lockExternalTaskOnce(ServiceTasks.BIKE_LEASING_ORDER_BIKE);
        orderBikeWhileTheDealerHasNone(); // -> parks on the clarify-alternative task
        acceptAlternative();
        ExternalTask reordered = lockExternalTaskOnce(ServiceTasks.BIKE_LEASING_ORDER_BIKE);

        // then
        Assertions.assertThat(redelivered.getActivityInstanceId()).isEqualTo(delivered.getActivityInstanceId());
        Assertions.assertThat(reordered.getActivityInstanceId()).isNotEqualTo(delivered.getActivityInstanceId());

        verify(sendContract).sendContract(eq(application), any());
        verify(issuePolicy).issuePolicy(eq(application), any());
        verify(orderBike).orderBike(application, new BikeId("BIKE-TEST"));
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("bike unavailable - declining the alternative reverses contract and policy without cancelling an order")
    void bikeUnavailableDecliningTheAlternativeReversesContractAndPolicyWithoutCancellingAnOrder() {
        // given
        String businessKey = submitUntilBikeUnavailable();
        ProcessInstance instance = driver.findInstance(businessKey);
        ApplicationId application = ApplicationId.of(businessKey);

        // when
        driver.completeUserTask(
                FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID,
                Map.of(FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.getValue(), false)); // -> compensation
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_POLICY);
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_CONTRACT);
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CANCELLATION_CONFIRMATION); // -> end cancelled

        // then
        assertThat(instance)
                .isEnded()
                .hasPassed(PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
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
                        .end(next -> next.endEventContractCancelled())
                        .getDistinctIds())
                .hasNotPassed(
                        FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID,
                        FlowNodes.EndEventLeasingActive.ELEMENT_ID);

        verify(sendContract).sendContract(eq(application), any());
        verify(issuePolicy).issuePolicy(eq(application), any());
        verify(orderBike).orderBike(application, new BikeId("BIKE-TEST"));
        verify(cancelPolicy).cancelPolicy(eq(application), any());
        verify(cancelContract).cancelContract(eq(application), any());
        verify(sendCancellationConfirmation).sendCancellationConfirmation(eq(application), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("abort while clarifying an alternative - compensates contract and policy without cancelling an order")
    void abortWhileClarifyingAnAlternativeCompensatesContractAndPolicyWithoutCancellingAnOrder() {
        // given
        String businessKey = submitUntilBikeUnavailable();
        ProcessInstance instance = driver.findInstance(businessKey);
        ApplicationId application = ApplicationId.of(businessKey);

        // when
        driver.correlateMessage(Messages.MIRAVELO_APPLICATION_WITHDRAWN, businessKey); // -> compensation
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_POLICY);
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_CONTRACT);
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CANCELLATION_CONFIRMATION); // -> end cancelled

        // then
        assertThat(instance)
                .isEnded()
                .hasPassed(PathWalk.from(FlowNodes.StartEventLeasingRequestReceived.INSTANCE)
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
                        .enter(
                                FlowNodes.SubProcessApplicationWithdrawn.INSTANCE,
                                start -> start.startEventApplicationWithdrawn())
                        .then(next -> next.eventReverseApplication())
                        .throwingCompensation(
                                FlowNodes.EventCompensateContract.INSTANCE,
                                next -> next.serviceTaskCancelContract())
                        .throwingCompensation(
                                FlowNodes.EventCompensateInsurance.INSTANCE,
                                next -> next.serviceTaskCancelPolicy())
                        .then(next -> next.serviceTaskSendCancellationConfirmation())
                        .end(next -> next.endEventApplicationCancelled())
                        .getDistinctIds())
                .hasNotPassed(FlowNodes.CallActivityCancelBikeOrder.ELEMENT_ID);

        verify(sendContract).sendContract(eq(application), any());
        verify(issuePolicy).issuePolicy(eq(application), any());
        verify(orderBike).orderBike(application, new BikeId("BIKE-TEST"));
        verify(cancelPolicy).cancelPolicy(eq(application), any());
        verify(cancelContract).cancelContract(eq(application), any());
        verify(sendCancellationConfirmation).sendCancellationConfirmation(eq(application), any());
        verifyNoMoreInteractions(useCases());
    }

    @Test
    @DisplayName("abort after an accepted alternative - cancels the one placed order exactly once")
    void abortAfterAnAcceptedAlternativeCancelsTheOnePlacedOrderExactlyOnce() {
        // given
        String businessKey = submitUntilBikeUnavailable();
        ProcessInstance instance = driver.findInstance(businessKey);
        ApplicationId application = ApplicationId.of(businessKey);

        // when
        acceptAlternative();
        workers.handle(ServiceTasks.BIKE_LEASING_ORDER_BIKE); // the re-order succeeds
        driver.correlateMessage(Messages.MIRAVELO_APPLICATION_WITHDRAWN, businessKey); // -> compensation
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_POLICY);
        workers.handle(ServiceTasks.BIKE_LEASING_CANCEL_CONTRACT);
        // the dealer cancels the order
        dealerCanCancelOrder(true); // -> order reversed without a return to clarify
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CANCELLATION_CONFIRMATION); // -> end cancelled

        // then
        assertThat(instance).isEnded().hasPassed(FlowNodes.EndEventApplicationCancelled.ELEMENT_ID);
        long orderCancellations = engine.getHistoryService()
                .createHistoricProcessInstanceQuery()
                .processDefinitionKey(CancelBikeOrderProcessApi.PROCESS_ID.getValue())
                .count();
        Assertions.assertThat(orderCancellations).isEqualTo(1);

        verify(sendContract).sendContract(eq(application), any());
        verify(issuePolicy).issuePolicy(eq(application), any());
        verify(orderBike).orderBike(application, new BikeId("BIKE-TEST"));
        verify(orderBike).orderBike(application, new BikeId("BIKE-ALT"));
        verify(cancelPolicy).cancelPolicy(eq(application), any());
        verify(cancelContract).cancelContract(eq(application), any());
        verify(requestCancellation).requestCancellation(new OrderId("ORDER-1"));
        verify(sendCancellationConfirmation).sendCancellationConfirmation(eq(application), any());
        verifyNoMoreInteractions(useCases());
    }

    /** Drives a submitted application through the signed contract and the issued policy: the bike order waits for its worker. */
    private String submitUntilBikeOrder() {
        String businessKey = submit(35, 3500.0);
        workers.handle(ServiceTasks.BIKE_LEASING_SEND_CONTRACT); // -> signature wait state
        driver.correlateMessage(Messages.MIRAVELO_CONTRACT_SIGNED, businessKey); // forks into insurance + bike order
        workers.handle(ServiceTasks.BIKE_LEASING_ISSUE_INSURANCE_POLICY);
        return businessKey;
    }

    /** Reports the handover and lets the withdrawal period elapse: the leasing becomes active. */
    private void reportHandoverAndActivate(String businessKey) {
        driver.correlateMessage(Messages.MIRAVELO_HANDOVER_REPORTED, businessKey); // -> withdrawal-period timer
        driver.fireTimer(FlowNodes.EventWithdrawalPeriodElapsed.INSTANCE);
        workers.handle(ServiceTasks.BIKE_LEASING_ACTIVATE_LEASING);
    }

    /** Drives a signed, insured application to the clarify-alternative task: the dealer has no bike. */
    private String submitUntilBikeUnavailable() {
        String businessKey = submitUntilBikeOrder();
        orderBikeWhileTheDealerHasNone(); // -> parks on the clarify-alternative task
        return businessKey;
    }

    /** Locks the waiting external task of the topic and lets the lock lapse, as when a worker's completion is lost. */
    private ExternalTask lockExternalTaskOnce(String topicName) {
        ExternalTask task = engine.getExternalTaskService().createExternalTaskQuery().topicName(topicName).notLocked().singleResult();
        engine.getExternalTaskService().lock(task.getId(), "lost-worker", 60_000L);
        engine.getExternalTaskService().unlock(task.getId());
        return task;
    }

    /** The dealer reports the bike as unavailable, so the order worker raises the BPMN error; a later re-order succeeds. */
    private void orderBikeWhileTheDealerHasNone() {
        doReturn(new OrderBikeUseCase.Response.Unavailable()).when(orderBike).orderBike(any(), any());
        workers.handle(ServiceTasks.BIKE_LEASING_ORDER_BIKE);
        doReturn(new OrderBikeUseCase.Response.Ordered(new OrderId("ORDER-1"))).when(orderBike).orderBike(any(), any());
    }

    /** The dealer answers whether the placed order can still be cancelled. */
    private void dealerCanCancelOrder(boolean possible) {
        doReturn(possible).when(requestCancellation).requestCancellation(new OrderId("ORDER-1"));
        workers.handle(ServiceTasks.BIKE_LEASING_REQUEST_CANCELLATION);
    }

    private void acceptAlternative() {
        driver.completeUserTask(
                FlowNodes.UserTaskClarifyAlternative.ELEMENT_ID,
                Map.of(
                        FlowNodes.UserTaskClarifyAlternative.Variables.ALTERNATIVE_FOUND.getValue(), true,
                        FlowNodes.UserTaskClarifyAlternative.Variables.BIKE_ID.getValue(), "BIKE-ALT"));
    }

    /** Every use case behind a worker, so a scenario can confirm that no other one was called. */
    private Object[] useCases() {
        return new Object[] {
            sendContract, sendReminder, reject, issuePolicy, orderBike, activateLeasing,
            cancelPolicy, cancelContract, sendCancellationConfirmation, requestCancellation, bookCosts,
        };
    }

    private String submit(int age, double income) {
        return submit(age, income, "BIKE-TEST");
    }

    /** Starts the process through its message start event, keyed by a fresh application business key. */
    private String submit(int age, double income, String bikeId) {
        String businessKey = UUID.randomUUID().toString();
        driver.startLeasing(businessKey, age, income, bikeId);
        return businessKey;
    }
}
