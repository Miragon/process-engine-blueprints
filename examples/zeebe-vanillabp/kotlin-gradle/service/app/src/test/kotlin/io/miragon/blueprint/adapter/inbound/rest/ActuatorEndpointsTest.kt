package io.miragon.blueprint.adapter.inbound.rest

import io.miragon.common.test.cluster.CamundaClusterTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/**
 * Smoke-tests the operational surface: the actuator probes and the Prometheus scrape endpoint must
 * respond so orchestrators (liveness/readiness) and monitoring can rely on them.
 *
 * Boots a full servlet context the same way [OpenApiSpecExportTest]
 * does — the `test` profile is `web-application-type=none`, so we override it to `servlet`. VanillaBP needs a
 * Camunda cluster to start (it deploys the models to it), so the context runs on the cluster
 * [CamundaClusterTest] provides; the H2 datasource backs the built-in `db` health indicator and the
 * cluster the `vanillabp` one, and both report `UP`.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.main.web-application-type=servlet"],
)
@ActiveProfiles("test")
class ActuatorEndpointsTest : CamundaClusterTest() {

    @Value("\${local.server.port}")
    private var port: Int = 0

    @Test
    fun `health endpoint reports UP`() {
        val response = get("/actuator/health")
        assertThat(response.statusCode()).isEqualTo(200)
        assertThat(response.body()).contains("\"status\":\"UP\"")
    }

    @Test
    fun `liveness probe responds`() {
        val response = get("/actuator/health/liveness")
        assertThat(response.statusCode()).isEqualTo(200)
        assertThat(response.body()).contains("\"status\":\"UP\"")
    }

    @Test
    fun `readiness probe responds`() {
        val response = get("/actuator/health/readiness")
        assertThat(response.statusCode()).isEqualTo(200)
        assertThat(response.body()).contains("\"status\":\"UP\"")
    }

    @Test
    fun `prometheus endpoint exposes metrics`() {
        val response = get("/actuator/prometheus")
        assertThat(response.statusCode()).isEqualTo(200)
        assertThat(response.body()).contains("# HELP")
    }

    private fun get(path: String): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI.create("http://localhost:$port$path")).GET().build()
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
    }
}
