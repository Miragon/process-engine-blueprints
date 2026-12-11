package io.miragon.blueprint.adapter.outbound.engine

import io.miragon.blueprint.adapter.outbound.engine.LeasingProcessOutboxPublisher.EngineCommand
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.leasing.testLeasingApplication
import io.mockk.mockk
import io.mockk.verify
import io.namastack.outbox.Outbox
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.cibseven.rest.client.api.TaskApi
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient

class RemoteLeasingProcessAdapterTest {

    private lateinit var server: MockRestServiceServer
    private lateinit var underTest: RemoteLeasingProcessAdapter
    private val outbox = mockk<Outbox>(relaxed = true)

    private val application = testLeasingApplication()
    private val applicationId = application.id.value.toString()

    @BeforeEach
    fun setUp() {
        val builder = RestClient.builder().baseUrl("http://engine/engine-rest")
        server = MockRestServiceServer.bindTo(builder).build()
        underTest = RemoteLeasingProcessAdapter(outbox, TaskApi(builder.build()))
    }

    @Test
    fun `schedules the start of the process under the application id`() {
        // when
        underTest.submitRequest(application)

        // then
        val variables = mapOf<String, Any>(
            "applicationId" to applicationId,
            "bikeId" to application.bikeId.value,
            "monthlyNetIncome" to application.monthlyNetIncome,
            "age" to application.age,
        )
        verify {
            outbox.schedule(
                EngineCommand.StartProcessByMessage(applicationId, "miravelo.leasingRequestReceived", variables),
                applicationId,
            )
        }
    }

    @Test
    fun `schedules a message under the application id`() {
        // when
        underTest.correlateApplicationWithdrawn(application.id)

        // then
        verify {
            outbox.schedule(EngineCommand.CorrelateMessage(applicationId, "miravelo.applicationWithdrawn"), applicationId)
        }
    }

    @Test
    fun `schedules the completion of the task it looks up by business key`() {
        // given: one active clarify-alternative task for the application
        server.expect(requestTo(containsString("/task?")))
            .andExpect(queryParam("processInstanceBusinessKey", applicationId))
            .andExpect(queryParam("taskDefinitionKey", "userTask_clarifyAlternative"))
            .andRespond(withSuccess("""[{"id":"task-1"}]""", MediaType.APPLICATION_JSON))

        // when
        underTest.completeAlternativeClarification(application.id, alternativeFound = true, bikeId = BikeId("BIKE-100"))

        // then
        val variables = mapOf<String, Any>("alternativeFound" to true, "bikeId" to "BIKE-100")
        verify { outbox.schedule(EngineCommand.CompleteUserTask(applicationId, "task-1", variables), applicationId) }
        server.verify()
    }

    @Test
    fun `fails in the request when no active task exists`() {
        // given: the engine reports no active task
        server.expect(requestTo(containsString("/task?")))
            .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON))

        // when / then: the action is not available, and nothing is scheduled
        assertThatThrownBy { underTest.completeReturnClarification(application.id) }
            .isInstanceOf(NoSuchElementException::class.java)
            .hasMessageContaining("No active task")
        verify(exactly = 0) { outbox.schedule(any(), any<String>()) }
    }
}
