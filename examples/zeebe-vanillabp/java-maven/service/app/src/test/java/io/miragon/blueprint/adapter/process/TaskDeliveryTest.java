package io.miragon.blueprint.adapter.process;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.miragon.blueprint.adapter.outbound.db.LeasingApplicationJpaRepository;
import io.miragon.blueprint.application.port.inbound.SendSignatureReminderUseCase;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.CustomerName;
import io.miragon.blueprint.domain.leasing.Email;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.leasing.LeasingStatus;
import io.vanillabp.bpmsdouble.DummyDeploymentService;
import io.vanillabp.bpmsdouble.DummyTaskWiringSource;
import io.vanillabp.integration.adapter.spi.workflowtask.BpmnTaskSpec;
import io.vanillabp.integration.adapter.spi.workflowtask.TaskInvocationContext;
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskOutcome;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * What VanillaBP 2 does when a BPMS delivers the same task twice. A BPMS which never learned the outcome of a task, because
 * the answer got lost, hands the task out again, and the handler would run a second time: a second mail, a second order.
 * VanillaBP writes a record of each delivery in the transaction of the handler and answers a repeated delivery from it,
 * without calling the handler (VanillaBP 1 left that to every handler, see the guards in the services).
 *
 * <p>No cluster can be made to hand out a task twice on request, so VanillaBP's BPMS double plays the BPMS: the test
 * delivers tasks to the real handlers of the application, with delivery ids it chooses. The double ranks above the Camunda 8
 * adapter, which stays configured but has no cluster to reach (its address is one nobody listens at, so that a developer's
 * stack on {@code localhost:8080} is never touched). The double parses no model: {@link BpmsDouble} names the tasks of
 * the two processes.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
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
        })
@ActiveProfiles("test")
@DirtiesContext
@Import(TaskDeliveryTest.BpmsDouble.class)
class TaskDeliveryTest {

    private static final String MODULE = "bike-leasing";
    private static final String PROCESS = "bikeLeasingProcess";

    // A database of its own: VanillaBP's delivery log lives in it, and the outbox of a context which is still around
    // would take work from the next one.
    @DynamicPropertySource
    static void aDatabaseOfItsOwn(DynamicPropertyRegistry registry) {
        String database = "jdbc:h2:mem:bikeleasing-%s;DB_CLOSE_DELAY=-1".formatted(UUID.randomUUID());
        registry.add("spring.datasource.url", () -> database);
    }

    @Autowired
    private ApplicationContext context;

    @Autowired
    private LeasingApplicationJpaRepository aggregates;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private MeterRegistry meters;

    @MockitoBean
    private SendSignatureReminderUseCase sendSignatureReminderUseCase;

    @Test
    void aTaskWhichTheBpmsDeliversTwiceRunsItsHandlerOnce() {
        ApplicationId id = storedApplication();
        DummyDeploymentService bpms =
                context.getBean("DummyAdapter_DeploymentService_test", DummyDeploymentService.class);

        // when: the BPMS delivers the same task twice
        WorkflowTaskOutcome first = bpms.invokeTask(MODULE, PROCESS, delivery(id, "job-1"));
        WorkflowTaskOutcome second = bpms.invokeTask(MODULE, PROCESS, delivery(id, "job-1"));

        // then: the handler ran once, and both deliveries were answered as done
        assertThat(first.kind()).isEqualTo(WorkflowTaskOutcome.Kind.COMPLETED);
        assertThat(second.kind()).isEqualTo(WorkflowTaskOutcome.Kind.COMPLETED);
        verify(sendSignatureReminderUseCase, times(1)).sendSignatureReminder(any());
        // the record of the delivery exists once, and the repeated delivery was counted
        assertThat(deliveryRecordsOf(id)).isEqualTo(1);
        assertThat(deduplicatedDeliveries()).isEqualTo(1.0);
    }

    @Test
    void theNextDeliveryOfTheSameTaskOfTheSameWorkflowIsAnotherTask() {
        ApplicationId id = storedApplication();
        DummyDeploymentService bpms =
                context.getBean("DummyAdapter_DeploymentService_test", DummyDeploymentService.class);

        // when: two deliveries with different ids arrive, as for a process which reaches the task twice
        bpms.invokeTask(MODULE, PROCESS, delivery(id, "job-1"));
        bpms.invokeTask(MODULE, PROCESS, delivery(id, "job-2"));

        // then: the handler ran for both, and each has its record
        verify(sendSignatureReminderUseCase, times(2)).sendSignatureReminder(any());
        assertThat(deliveryRecordsOf(id)).isEqualTo(2);
    }

    /**
     * One delivery of the reminder task, as the adapter of a BPMS builds it; the delivery id stays when the BPMS repeats it.
     * A BPMS never hands the same id out for two workflows (a job key is unique), and VanillaBP takes it for the sign of a
     * BPMS which was reset when it does, so the id of a delivery belongs to the application.
     */
    private TaskInvocationContext delivery(ApplicationId id, String job) {
        String deliveryId = "%s/%s".formatted(id.value(), job);
        return new TaskInvocationContext() {

            @Override
            public String getAdapterId() {
                return "test";
            }

            @Override
            public String getTaskDefinition() {
                return ServiceTasks.MIRAVELO_SEND_REMINDER_MAIL;
            }

            @Override
            public String getWorkflowAggregateId() {
                return id.value().toString();
            }

            @Override
            public String getDeliveryId() {
                return deliveryId;
            }
        };
    }

    private ApplicationId storedApplication() {
        LeasingApplication application = new LeasingApplication(
                ApplicationId.newId(),
                new CustomerName("Test Customer"),
                new Email("test@example.com"),
                35,
                3500.0,
                new BikeId("BIKE-TEST"),
                LeasingStatus.RECEIVED,
                LocalDateTime.now(),
                null,
                null);
        aggregates.save(LeasingApplicationAggregate.of(application));
        return application.id();
    }

    private int deliveryRecordsOf(ApplicationId id) {
        return new JdbcTemplate(dataSource)
                .queryForObject(
                        "SELECT COUNT(*) FROM VANILLABP_TASK_DELIVERY WHERE AGGREGATE_ID = ?",
                        Integer.class,
                        id.value().toString());
    }

    /** What VanillaBP counts when it answers a repeated delivery from the record: a rising rate means the BPMS hands out work again. */
    private double deduplicatedDeliveries() {
        return meters.get("vanillabp.task.redeliveries.deduplicated").counters().stream()
                .mapToDouble(Counter::count)
                .sum();
    }

    /** Stands in for the BPMN models, which the double does not parse: the files, and the tasks of each process. */
    @TestConfiguration(proxyBeanMethods = false)
    static class BpmsDouble {

        @Bean
        DummyTaskWiringSource bikeLeasingModels() {
            return new DummyTaskWiringSource() {

                @Override
                public Collection<BpmnTaskSpec> tasksOf(String adapterId, String workflowModuleId, String bpmnProcessId) {
                    return switch (bpmnProcessId) {
                        case "bikeLeasingProcess" -> List.of(
                                task(ServiceTasks.MIRAVELO_SEND_CONTRACT),
                                task(ServiceTasks.MIRAVELO_SEND_REMINDER_MAIL),
                                task(ServiceTasks.MIRAVELO_SEND_REJECTION),
                                task(ServiceTasks.MIRAVELO_ISSUE_INSURANCE_POLICY),
                                task(ServiceTasks.MIRAVELO_ORDER_BIKE),
                                task(ServiceTasks.MIRAVELO_ACTIVATE_LEASING),
                                task(ServiceTasks.MIRAVELO_CANCEL_CONTRACT),
                                task(ServiceTasks.MIRAVELO_CANCEL_POLICY),
                                task(ServiceTasks.MIRAVELO_SEND_CANCELLATION_CONFIRMATION),
                                BpmnTaskSpec.userTask("clarifyAlternative", "clarifyAlternative"));
                        case "cancelBikeOrder" -> List.of(
                                task(ServiceTasks.MIRAVELO_REQUEST_CANCELLATION),
                                task(ServiceTasks.MIRAVELO_BOOK_COSTS),
                                BpmnTaskSpec.userTask("clarifyReturn", "clarifyReturn"));
                        default -> List.of();
                    };
                }

                @Override
                public List<String> executableProcessesOf(String adapterId, String workflowModuleId, String filename) {
                    return switch (filename) {
                        case "bike-leasing.bpmn" -> List.of("bikeLeasingProcess");
                        case "cancel-bike-order.bpmn" -> List.of("cancelBikeOrder");
                        default -> List.of();
                    };
                }
            };
        }

        private static BpmnTaskSpec task(String taskDefinition) {
            return new BpmnTaskSpec(taskDefinition, taskDefinition);
        }
    }
}
