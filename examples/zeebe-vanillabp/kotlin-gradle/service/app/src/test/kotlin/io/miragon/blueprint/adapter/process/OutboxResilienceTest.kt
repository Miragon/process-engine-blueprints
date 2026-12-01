package io.miragon.blueprint.adapter.process

import io.camunda.client.CamundaClient
import io.miragon.blueprint.adapter.outbound.db.LeasingApplicationJpaRepository
import io.miragon.blueprint.application.port.inbound.SubmitLeasingRequestUseCase
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.CustomerName
import io.miragon.blueprint.domain.leasing.Email
import io.miragon.common.test.cluster.CamundaCluster
import io.miragon.common.test.cluster.CamundaClusterTest
import io.vanillabp.integration.test.utils.outbox.PhaseTwoOutboxReader
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import javax.sql.DataSource

/**
 * What VanillaBP 2's outbox buys: a customer who submits while the Camunda cluster does not answer is not turned away, and
 * the start is not lost. VanillaBP writes the start as an entry of its outbox in the transaction which stores the
 * application, and sends it after the commit; what could not be sent stays in the outbox and is sent again until the
 * cluster takes it. (VanillaBP 1 sent from memory after the commit, so a start which failed, or a service which died in
 * between, lost the process.)
 *
 * The cluster is frozen with `docker pause`, the way a network partition looks to the service: connections open,
 * nothing answers. Only the start is shown: the other calls (signing, the handover report, the withdrawal) first ask the
 * cluster whether the process is there, and fail at once during an outage. The freeze is short on purpose: a broker whose clock
 * moved by more than ten seconds between two of its ticks flags itself as blocked.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class OutboxResilienceTest : CamundaClusterTest() {

    @Autowired
    private lateinit var camundaClient: CamundaClient

    @Autowired
    private lateinit var aggregates: LeasingApplicationJpaRepository

    @Autowired
    private lateinit var submitLeasingRequestUseCase: SubmitLeasingRequestUseCase

    @Autowired
    private lateinit var dataSource: DataSource

    /** Runs before the cleanup of the base class, which talks to the cluster: a failed test must not leave it frozen. */
    @AfterEach
    fun theClusterRunsAgain() {
        CamundaCluster.resume()
    }

    @Test
    fun `a submission during an outage starts the process once the cluster is back`() {
        val outbox = PhaseTwoOutboxReader.ofTheVanillaBpOutbox(dataSource)

        // given: the cluster does not answer
        CamundaCluster.pause()

        // when: a customer submits a leasing request
        val id =
            submitLeasingRequestUseCase.submit(
                SubmitLeasingRequestUseCase.Command(
                    customerName = CustomerName("Test Customer"),
                    email = Email("test@example.com"),
                    age = 35,
                    monthlyNetIncome = 3500.0,
                    bikeId = BikeId("BIKE-TEST"),
                    bikeModel = "Test Bike 100",
                ),
            )

        // then: the application is stored, and its start waits in the outbox
        assertThat(aggregates.findById(id.value.toString())).isPresent()
        val waiting = entriesOf(outbox, id)
        assertThat(waiting).hasSize(1)
        val start = waiting.first()
        assertThat(start.isWaiting).isTrue()

        // when: the cluster answers again a moment later
        Thread.sleep(Duration.ofSeconds(3))
        CamundaCluster.resume()

        // then: the process was started, exactly once (the cluster recognises a repeated start of the same application)
        assertThat(awaitProcessInstances(id)).hasSize(1)
        // and the entry is done
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(250))
            .untilAsserted {
                assertThat(entriesOf(outbox, id))
                    .filteredOn { it.id() == start.id() }
                    .singleElement()
                    .satisfies({ assertThat(it.wasDispatched()).isTrue() })
            }
    }

    private fun entriesOf(outbox: PhaseTwoOutboxReader, id: ApplicationId): List<PhaseTwoOutboxReader.Entry> =
        outbox.entries().filter { id.value.toString() == it.aggregateId() }

    /** The instances of the process which belong to this application; the cluster keeps those of earlier tests. */
    private fun awaitProcessInstances(id: ApplicationId): List<Long> {
        var keys = emptyList<Long>()
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted {
                val instances = camundaClient.newProcessInstanceSearchRequest()
                    .filter {
                        it.processDefinitionId(BikeLeasingProcessProcessApi.PROCESS_ID.value)
                        // the engine keeps a text variable as JSON, and the filter compares that spelling
                        it.variables(mapOf("applicationId" to "\"${id.value}\""))
                    }
                    .send()
                    .join()
                    .items()
                assert(instances.isNotEmpty()) { "the process of ${id.value} was not started" }
                keys = instances.map { it.processInstanceKey }
            }
        return keys
    }
}
