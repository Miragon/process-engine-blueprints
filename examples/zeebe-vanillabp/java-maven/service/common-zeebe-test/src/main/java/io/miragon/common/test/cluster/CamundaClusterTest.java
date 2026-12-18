package io.miragon.common.test.cluster;

import io.camunda.client.CamundaClient;
import io.camunda.client.api.response.PartitionBrokerHealth;
import io.camunda.client.api.search.enums.ProcessInstanceState;
import io.camunda.client.api.search.response.ProcessInstance;
import java.time.Duration;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.awaitility.core.ConditionTimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Base class of a process test which runs on the one {@link CamundaCluster} of this JVM. The subclass keeps its own
 * {@code @SpringBootTest}, {@code @CamundaSpringProcessTest} and {@code @ActiveProfiles("test")}.
 *
 * <p>What it takes care of, and why:
 * <ul>
 *   <li>The cluster is started before the context, and its addresses reach both the VanillaBP adapter
 *       ({@code vanillabp.adapters.camunda8.*}) and Camunda Process Test ({@code camunda.client.*}, remote runtime).</li>
 *   <li>{@code camunda.process-test.data-deletion-mode=none}: with the default, Camunda Process Test purges the cluster
 *       after every test method. That removes the deployment the adapter made when the context started, and it starts the
 *       keys of jobs and instances over, which VanillaBP's delivery log would take for repeated deliveries.</li>
 *   <li>{@code camunda.process-test.clock-reset-enabled=false}: the cluster's clock only ever moves forward. Camunda Process
 *       Test resets it after each test, and the purge above is what makes that safe, because the purge starts the broker's
 *       partition afresh. Without it the broker's timers, which were set while the clock was ahead, are due only when the
 *       clock gets there again: its health check, the end of every long poll of a job worker. The cluster would stay
 *       "unhealthy" and stop answering the workers until it is restarted.</li>
 *   <li>{@code @DirtiesContext}: Spring keeps a test context until the JVM ends, and a kept context keeps its job workers
 *       polling the shared cluster, where they take the jobs of the class which runs now.</li>
 *   <li>Every context gets a database of its own: VanillaBP's outbox and delivery log live in it, and the cluster counts
 *       job keys on, so a log of an earlier context must not answer a delivery of this one.</li>
 *   <li>After each test the instances which still run are cancelled: the data stays, and a waiting instance of an earlier
 *       test would fire its timers when a later test moves the clock. Then the cluster is made ready for the next test,
 *       see {@link #leaveTheClusterReadyForTheNextTest()}.</li>
 * </ul>
 */
@DirtiesContext
public abstract class CamundaClusterTest {

    /** The broker calls a stream processor blocked after ten seconds without a tick, and ticks every five: a step must stay clear of that. */
    private static final Duration CLOCK_STEP = Duration.ofSeconds(6);

    /** Eleven steps pass the minute after which the broker evaluates its health again. */
    private static final int CLOCK_STEPS = 11;

    /** How often the clock is stepped past the evaluation, in case the first time the broker was not ready to see it. */
    private static final int MAX_ROUNDS = 3;

    /** How long the tick which a step made due takes to run. */
    private static final Duration TICK_TIME = Duration.ofMillis(200);

    private static final Duration HEALTH_POLL_DELAY = Duration.ofMillis(300);
    private static final Duration HEALTH_POLL_INTERVAL = Duration.ofMillis(250);

    @Autowired
    private CamundaClient clusterClient;

    // A name no subclass is likely to repeat: Spring calls every such method of the class hierarchy, and a method of the same
    // name in a subclass would hide this one, so the application would start against no cluster at all.
    @DynamicPropertySource
    static void theCamundaClusterOfThisJvm(DynamicPropertyRegistry registry) {
        CamundaCluster.start();
        // computed once per context: a supplier is asked again on every read
        String database = "jdbc:h2:mem:bikeleasing-%s;DB_CLOSE_DELAY=-1".formatted(UUID.randomUUID());
        registry.add("spring.datasource.url", () -> database);
        registry.add("vanillabp.adapters.camunda8.rest-address", CamundaCluster::restAddress);
        registry.add("vanillabp.adapters.camunda8.grpc-address", CamundaCluster::grpcAddress);
        registry.add("camunda.client.rest-address", CamundaCluster::restAddress);
        registry.add("camunda.client.grpc-address", CamundaCluster::grpcAddress);
        // the client Camunda Process Test builds from camunda.client.* must not use gRPC against an unprotected-API cluster
        registry.add("camunda.client.prefer-rest-over-grpc", () -> "true");
        registry.add("camunda.process-test.runtime-mode", () -> "remote");
        registry.add("camunda.process-test.data-deletion-mode", () -> "none");
        registry.add("camunda.process-test.clock-reset-enabled", () -> "false");
        registry.add("camunda.process-test.remote.camunda-monitoring-api-address", CamundaCluster::monitoringAddress);
    }

    /**
     * Cancels what still runs and leaves the broker with healthy partitions. Camunda Process Test checks that before every
     * test and gives up after ten seconds, while a clock jump of the previous test can leave the broker's stream processor
     * flagged for up to a minute: the broker calls it "blocked" when its own clock is more than ten seconds ahead of the
     * processor's last tick, which a jump of days does. The evaluation which sets the flag and the tick fall due together
     * when the clock moves, on different threads, and when the evaluation comes first it sees the old tick. The processor is
     * fine a moment later, but the broker evaluates again only a minute after the last evaluation.
     *
     * <p>So the clock is moved on in small steps, which the tick can follow: no evaluation sees a tick which is more than a
     * step old, and the step which passes the minute makes the evaluation due at a moment when it finds the processor alive.
     * (One big step is a coin toss each time.)
     */
    @AfterEach
    void leaveTheClusterReadyForTheNextTest() throws InterruptedException {
        cancelTheInstancesWhichStillRun();
        stepTheClockUntilThePartitionsAreHealthy();
    }

    private void cancelTheInstancesWhichStillRun() {
        for (ProcessInstance instance : clusterClient.newProcessInstanceSearchRequest()
                .filter(filter -> filter.state(ProcessInstanceState.ACTIVE))
                .send()
                .join()
                .items()) {
            // a called process ends with its caller, and a child cannot be cancelled on its own
            if (instance.getParentProcessInstanceKey() != null) {
                continue;
            }
            try {
                clusterClient.newCancelInstanceCommand(instance.getProcessInstanceKey()).send().join();
            } catch (RuntimeException alreadyGone) {
                // it ended between the search and the command
            }
        }
    }

    private void stepTheClockUntilThePartitionsAreHealthy() throws InterruptedException {
        for (int round = 1; !partitionsAreHealthy(); round++) {
            if (round > MAX_ROUNDS) {
                throw new IllegalStateException("The partitions of the Camunda cluster stay unhealthy");
            }
            for (int step = 0; step < CLOCK_STEPS; step++) {
                CamundaCluster.increaseClock(CLOCK_STEP);
                Thread.sleep(TICK_TIME);
            }
            partitionsAreHealthyWithin(Duration.ofSeconds(2));
        }
    }

    private boolean partitionsAreHealthyWithin(Duration timeout) {
        try {
            // the evaluation which the last step made due runs within moments, and the topology follows it
            Awaitility.await("the partitions of the cluster are healthy")
                    .pollDelay(HEALTH_POLL_DELAY)
                    .pollInterval(HEALTH_POLL_INTERVAL)
                    .atMost(timeout)
                    .until(this::partitionsAreHealthy);
            return true;
        } catch (ConditionTimeoutException stillFlagged) {
            return false;
        }
    }

    private boolean partitionsAreHealthy() {
        return clusterClient.newTopologyRequest().send().join().getBrokers().stream()
                .flatMap(broker -> broker.getPartitions().stream())
                .allMatch(partition -> partition.getHealth() == PartitionBrokerHealth.HEALTHY);
    }
}
