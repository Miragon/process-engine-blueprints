package io.miragon.blueprint.adapter.process;

import static org.assertj.core.api.Assertions.assertThat;

import io.camunda.client.CamundaClient;
import io.miragon.blueprint.adapter.outbound.db.LeasingApplicationJpaRepository;
import io.miragon.blueprint.application.port.inbound.SubmitLeasingRequestUseCase;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.CustomerName;
import io.miragon.blueprint.domain.leasing.Email;
import io.miragon.common.test.cluster.CamundaCluster;
import io.miragon.common.test.cluster.CamundaClusterTest;
import io.vanillabp.integration.test.utils.outbox.PhaseTwoOutboxReader;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.sql.DataSource;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * What VanillaBP 2's outbox buys: a customer who submits while the Camunda cluster does not answer is not turned away, and
 * the start is not lost. VanillaBP writes the start as an entry of its outbox in the transaction which stores the
 * application, and sends it after the commit; what could not be sent stays in the outbox and is sent again until the
 * cluster takes it. (VanillaBP 1 sent from memory after the commit, so a start which failed, or a service which died in
 * between, lost the process.)
 *
 * <p>The cluster is frozen with {@code docker pause}, the way a network partition looks to the service: connections open,
 * nothing answers. Only the start is shown: the other calls (signing, the handover report, the withdrawal) first ask the
 * cluster whether the process is there, and fail at once during an outage. The freeze is short on purpose: a broker whose clock
 * moved by more than ten seconds between two of its ticks flags itself as blocked.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class OutboxResilienceTest extends CamundaClusterTest {

    @Autowired
    private CamundaClient camundaClient;

    @Autowired
    private LeasingApplicationJpaRepository aggregates;

    @Autowired
    private SubmitLeasingRequestUseCase submitLeasingRequestUseCase;

    @Autowired
    private DataSource dataSource;

    /** Runs before the cleanup of the base class, which talks to the cluster: a failed test must not leave it frozen. */
    @AfterEach
    void theClusterRunsAgain() {
        CamundaCluster.resume();
    }

    @Test
    void aSubmissionDuringAnOutageStartsTheProcessOnceTheClusterIsBack() throws InterruptedException {
        PhaseTwoOutboxReader outbox = PhaseTwoOutboxReader.ofTheVanillaBpOutbox(dataSource);

        // given: the cluster does not answer
        CamundaCluster.pause();

        // when: a customer submits a leasing request
        ApplicationId id = submitLeasingRequestUseCase.submit(
                new SubmitLeasingRequestUseCase.Command(
                        new CustomerName("Test Customer"),
                        new Email("test@example.com"),
                        35,
                        3500.0,
                        new BikeId("BIKE-TEST"),
                        "Test Bike 100"));

        // then: the application is stored, and its start waits in the outbox
        assertThat(aggregates.findById(id.value().toString())).isPresent();
        List<PhaseTwoOutboxReader.Entry> waiting = entriesOf(outbox, id);
        assertThat(waiting).hasSize(1);
        PhaseTwoOutboxReader.Entry start = waiting.getFirst();
        assertThat(start.isWaiting()).isTrue();

        // when: the cluster answers again a moment later
        Thread.sleep(Duration.ofSeconds(3));
        CamundaCluster.resume();

        // then: the process was started, exactly once (the cluster recognises a repeated start of the same application)
        assertThat(awaitProcessInstances(id)).hasSize(1);
        // and the entry is done
        Awaitility.await()
                .atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(250))
                .untilAsserted(() -> assertThat(entriesOf(outbox, id))
                        .filteredOn(entry -> entry.id().equals(start.id()))
                        .singleElement()
                        .satisfies(entry -> assertThat(entry.wasDispatched()).isTrue()));
    }

    private static List<PhaseTwoOutboxReader.Entry> entriesOf(PhaseTwoOutboxReader outbox, ApplicationId id) {
        return outbox.entries().stream()
                .filter(entry -> id.value().toString().equals(entry.aggregateId()))
                .toList();
    }

    /** The instances of the process which belong to this application; the cluster keeps those of earlier tests. */
    private List<Long> awaitProcessInstances(ApplicationId id) {
        List<Long> keys = new CopyOnWriteArrayList<>();
        Awaitility.await()
                .atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> {
                    var instances = camundaClient.newProcessInstanceSearchRequest()
                            .filter(filter -> {
                                filter.processDefinitionId(BikeLeasingProcessProcessApi.PROCESS_ID.getValue());
                                // the engine keeps a text variable as JSON, and the filter compares that spelling
                                filter.variables(Map.of("applicationId", "\"" + id.value() + "\""));
                            })
                            .send()
                            .join()
                            .items();
                    assertThat(instances).as("the process of " + id.value() + " was not started").isNotEmpty();
                    keys.clear();
                    instances.forEach(instance -> keys.add(instance.getProcessInstanceKey()));
                });
        return keys;
    }
}
