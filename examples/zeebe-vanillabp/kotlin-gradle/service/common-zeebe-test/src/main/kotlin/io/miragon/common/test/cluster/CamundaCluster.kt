package io.miragon.common.test.cluster

import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.utility.DockerImageName
import java.io.IOException
import java.io.UncheckedIOException
import java.net.HttpURLConnection.HTTP_MULT_CHOICE
import java.net.HttpURLConnection.HTTP_OK
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * The Camunda 8 cluster the process tests run against: one container per JVM, started before the first Spring context.
 *
 * VanillaBP's Camunda 8 adapter builds its own client while the application context starts, and it waits for a
 * cluster that answers searches. Camunda Process Test only starts its container after the context is loaded, so the
 * cluster has to exist earlier. This object starts it once, outside any JUnit lifecycle, and leaves stopping it to
 * Testcontainers' reaper when the JVM ends. One cluster per JVM is also what keeps VanillaBP's delivery log and the
 * identity of the cluster consistent: a second cluster next to a delivery log that belongs to the first makes the
 * application refuse to start.
 *
 * The image tag is an 8.10 patch release at or above 8.10.10, which the adapter's `job-lease: use` needs. Keep it
 * in step with `stack/docker-compose.yml`: Dependabot only bumps that file.
 */
object CamundaCluster {

    private const val IMAGE = "camunda/camunda:8.10.13"

    /** The database the cluster keeps its secondary storage in, so that the adapter can search it. */
    private const val SECONDARY_STORAGE = "jdbc:h2:mem:camunda;DB_CLOSE_DELAY=-1;MODE=PostgreSQL"

    private const val REST_PORT = 8080
    private const val GRPC_PORT = 26500
    private const val MONITORING_PORT = 9600
    private val STARTUP_TIMEOUT: Duration = Duration.ofMinutes(5)

    private var container: GenericContainer<*>? = null

    /** Starts the cluster if this JVM has not done so yet, and returns the running container. */
    @Synchronized
    fun start(): GenericContainer<*> {
        container?.let { return it }
        val cluster =
            Cluster()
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
                .waitingFor(
                    Wait
                        .forHttp("/actuator/health/status")
                        .forPort(MONITORING_PORT)
                        .forStatusCode(HTTP_OK)
                        .withStartupTimeout(STARTUP_TIMEOUT),
                )
        cluster.start()
        container = cluster
        return cluster
    }

    /** Where the REST API answers, e.g. `http://localhost:32770`. */
    fun restAddress(): String = address(REST_PORT)

    /** Where the gRPC gateway answers. */
    fun grpcAddress(): String = address(GRPC_PORT)

    /** Where the management API answers; Camunda Process Test uses it to move the clock. */
    fun monitoringAddress(): String = address(MONITORING_PORT)

    /**
     * Moves the clock of the cluster forward (what `processTestContext.increaseTime` does). The clock is never reset:
     * see [CamundaClusterTest].
     */
    fun increaseClock(duration: Duration) {
        val request =
            HttpRequest
                .newBuilder(URI.create(monitoringAddress() + "/actuator/clock/add"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""{"offsetMilli":${duration.toMillis()}}"""))
                .build()
        try {
            val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
            check(response.statusCode() in HTTP_OK until HTTP_MULT_CHOICE) {
                "The cluster did not move its clock: ${response.statusCode()} ${response.body()}"
            }
        } catch (e: IOException) {
            throw UncheckedIOException("The cluster did not move its clock", e)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IllegalStateException("Interrupted while the cluster moved its clock", e)
        }
    }

    /** Freezes the cluster, as if it had become unreachable: connections open, nothing answers. */
    fun pause() {
        val cluster = start()
        if (!isPaused(cluster)) {
            cluster.dockerClient.pauseContainerCmd(cluster.containerId).exec()
        }
    }

    /** Lets a paused cluster run again, and does nothing for one which runs: a test can call it as its safety net. */
    fun resume() {
        val cluster = start()
        if (isPaused(cluster)) {
            cluster.dockerClient.unpauseContainerCmd(cluster.containerId).exec()
        }
    }

    private fun isPaused(cluster: GenericContainer<*>): Boolean =
        cluster.dockerClient.inspectContainerCmd(cluster.containerId).exec().state.paused == true

    private fun address(port: Int): String {
        val cluster = start()
        return "http://${cluster.host}:${cluster.getMappedPort(port)}"
    }

    /** Testcontainers' self type, so that the builder calls above chain. */
    private class Cluster : GenericContainer<Cluster>(DockerImageName.parse(IMAGE))
}
