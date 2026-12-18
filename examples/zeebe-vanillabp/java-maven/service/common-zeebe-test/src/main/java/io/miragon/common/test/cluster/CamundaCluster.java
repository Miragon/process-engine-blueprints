package io.miragon.common.test.cluster;

import static java.net.HttpURLConnection.HTTP_MULT_CHOICE;
import static java.net.HttpURLConnection.HTTP_OK;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * The Camunda 8 cluster the process tests run against: one container per JVM, started before the first Spring context.
 *
 * <p>VanillaBP's Camunda 8 adapter builds its own client while the application context starts, and it waits for a
 * cluster that answers searches. Camunda Process Test only starts its container after the context is loaded, so the
 * cluster has to exist earlier. This class starts it once, outside any JUnit lifecycle, and leaves stopping it to
 * Testcontainers' reaper when the JVM ends. One cluster per JVM is also what keeps VanillaBP's delivery log and the
 * identity of the cluster consistent: a second cluster next to a delivery log that belongs to the first makes the
 * application refuse to start.
 *
 * <p>The image tag is an 8.10 patch release at or above 8.10.10, which the adapter's {@code job-lease: use} needs. Keep it
 * in step with {@code stack/docker-compose.yml}: Dependabot only bumps that file.
 */
public final class CamundaCluster {

    private static final String IMAGE = "camunda/camunda:8.10.13";

    /** The database the cluster keeps its secondary storage in, so that the adapter can search it. */
    private static final String SECONDARY_STORAGE = "jdbc:h2:mem:camunda;DB_CLOSE_DELAY=-1;MODE=PostgreSQL";

    private static final int REST_PORT = 8080;
    private static final int GRPC_PORT = 26500;
    private static final int MONITORING_PORT = 9600;
    private static final Duration STARTUP_TIMEOUT = Duration.ofMinutes(5);

    private static GenericContainer<?> container;

    private CamundaCluster() {
    }

    /**
     * Starts the cluster if this JVM has not done so yet.
     *
     * @return the running container
     */
    public static synchronized GenericContainer<?> start() {
        if (container == null) {
            GenericContainer<?> cluster = new GenericContainer<>(DockerImageName.parse(IMAGE))
                    .withExposedPorts(REST_PORT, GRPC_PORT, MONITORING_PORT)
                    // the settings Camunda Process Test gives the container it starts itself: REST without
                    // authentication or authorizations, an in-memory secondary storage the adapter's searches can read,
                    // exported at once
                    .withEnv("SPRING_PROFILES_ACTIVE", "broker,consolidated-auth,security")
                    .withEnv("CAMUNDA_SECURITY_AUTHENTICATION_UNPROTECTEDAPI", "true")
                    .withEnv("CAMUNDA_SECURITY_AUTHORIZATIONS_ENABLED", "false")
                    .withEnv("CAMUNDA_DATA_SECONDARYSTORAGE_TYPE", "rdbms")
                    .withEnv("CAMUNDA_DATA_SECONDARYSTORAGE_RDBMS_URL", SECONDARY_STORAGE)
                    .withEnv("CAMUNDA_DATA_SECONDARYSTORAGE_RDBMS_USERNAME", "sa")
                    .withEnv("CAMUNDA_DATA_SECONDARYSTORAGE_RDBMS_PASSWORD", "")
                    .withEnv("CAMUNDA_DATA_SECONDARYSTORAGE_RDBMS_FLUSHINTERVAL", "PT0S")
                    // lets Camunda Process Test move the clock (processTestContext.increaseTime)
                    .withEnv("ZEEBE_CLOCK_CONTROLLED", "true")
                    // the probe stack/docker-compose.yml uses as well
                    .waitingFor(Wait.forHttp("/actuator/health/status")
                            .forPort(MONITORING_PORT)
                            .forStatusCode(HTTP_OK)
                            .withStartupTimeout(STARTUP_TIMEOUT));
            cluster.start();
            container = cluster;
        }
        return container;
    }

    /** Where the REST API answers, e.g. {@code http://localhost:32770}. */
    public static String restAddress() {
        return address(REST_PORT);
    }

    /** Where the gRPC gateway answers. */
    public static String grpcAddress() {
        return address(GRPC_PORT);
    }

    /** Where the management API answers; Camunda Process Test uses it to move the clock. */
    public static String monitoringAddress() {
        return address(MONITORING_PORT);
    }

    /**
     * Moves the clock of the cluster forward (what {@code processTestContext.increaseTime} does). The clock is never reset:
     * see {@link CamundaClusterTest}.
     */
    public static void increaseClock(Duration duration) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(monitoringAddress() + "/actuator/clock/add"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"offsetMilli\":%d}".formatted(duration.toMillis())))
                .build();
        try {
            HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < HTTP_OK || response.statusCode() >= HTTP_MULT_CHOICE) {
                throw new IllegalStateException(
                        "The cluster did not move its clock: %d %s".formatted(response.statusCode(), response.body()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The cluster did not move its clock", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while the cluster moved its clock", e);
        }
    }

    /** Freezes the cluster, as if it had become unreachable: connections open, nothing answers. */
    public static void pause() {
        GenericContainer<?> cluster = start();
        if (!isPaused(cluster)) {
            cluster.getDockerClient().pauseContainerCmd(cluster.getContainerId()).exec();
        }
    }

    /** Lets a paused cluster run again, and does nothing for one which runs: a test can call it as its safety net. */
    public static void resume() {
        GenericContainer<?> cluster = start();
        if (isPaused(cluster)) {
            cluster.getDockerClient().unpauseContainerCmd(cluster.getContainerId()).exec();
        }
    }

    private static boolean isPaused(GenericContainer<?> cluster) {
        return Boolean.TRUE.equals(
                cluster.getDockerClient().inspectContainerCmd(cluster.getContainerId()).exec().getState().getPaused());
    }

    private static String address(int port) {
        GenericContainer<?> cluster = start();
        return "http://%s:%d".formatted(cluster.getHost(), cluster.getMappedPort(port));
    }
}
