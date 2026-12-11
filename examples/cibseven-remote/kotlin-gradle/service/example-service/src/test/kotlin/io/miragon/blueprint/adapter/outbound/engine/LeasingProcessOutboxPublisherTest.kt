package io.miragon.blueprint.adapter.outbound.engine

import io.miragon.blueprint.adapter.outbound.engine.LeasingProcessOutboxPublisher.EngineCommand
import io.namastack.outbox.handler.OutboxRecordMetadata
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.cibseven.rest.client.api.MessageApi
import org.cibseven.rest.client.api.ProcessInstanceApi
import org.cibseven.rest.client.api.TaskApi
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest
import org.springframework.test.web.client.response.MockRestResponseCreators.withServerError
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientResponseException
import java.time.Instant

class LeasingProcessOutboxPublisherTest {

    private lateinit var server: MockRestServiceServer
    private lateinit var underTest: LeasingProcessOutboxPublisher

    private val applicationId = "123e4567-e89b-12d3-a456-426614174000"
    private val firstAttempt = metadata(failureCount = 0)
    private val retry = metadata(failureCount = 1)

    @BeforeEach
    fun setUp() {
        val builder = RestClient.builder().baseUrl("http://engine/engine-rest")
        server = MockRestServiceServer.bindTo(builder).build()
        val client = builder.build()
        underTest = LeasingProcessOutboxPublisher(MessageApi(client), TaskApi(client), ProcessInstanceApi(client))
    }

    @Test
    fun `starts the process via its message start event with typed variables`() {
        // given: an engine that accepts the start message
        server.expect(requestTo("http://engine/engine-rest/message"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(jsonPath("$.messageName").value("miravelo.leasingRequestReceived"))
            .andExpect(jsonPath("$.businessKey").value(applicationId))
            .andExpect(jsonPath("$.processVariables.applicationId.value").value(applicationId))
            .andExpect(jsonPath("$.processVariables.monthlyNetIncome.type").value("Double"))
            .andExpect(jsonPath("$.processVariables.age.type").value("Integer"))
            .andRespond(withSuccess())

        // when
        underTest.send(startCommand(), firstAttempt)

        // then
        server.verify()
    }

    @Test
    fun `a repeated start finds the process of its business key and starts no second one`() {
        // given: the earlier attempt started the process
        server.expect(requestTo(containsString("/process-instance?")))
            .andExpect(queryParam("businessKey", applicationId))
            .andRespond(withSuccess("""[{"id":"instance-1"}]""", MediaType.APPLICATION_JSON))

        // when
        underTest.send(startCommand(), retry)

        // then: no start message was sent
        server.verify()
    }

    @Test
    fun `correlates a message by business key`() {
        // given: an engine that accepts the correlation
        server.expect(requestTo("http://engine/engine-rest/message"))
            .andExpect(jsonPath("$.messageName").value("miravelo.contractSigned"))
            .andExpect(jsonPath("$.businessKey").value(applicationId))
            .andRespond(withSuccess())

        // when
        underTest.send(EngineCommand.CorrelateMessage(applicationId, "miravelo.contractSigned"), firstAttempt)

        // then
        server.verify()
    }

    @Test
    fun `a message that does not correlate on the first attempt is an error`() {
        // given: no token waits for the message
        server.expect(requestTo("http://engine/engine-rest/message")).andRespond(withBadRequest())

        // when / then: the outbox tries again
        assertThatThrownBy {
            underTest.send(EngineCommand.CorrelateMessage(applicationId, "miravelo.contractSigned"), firstAttempt)
        }.isInstanceOf(RestClientResponseException::class.java)
    }

    @Test
    fun `a message that no longer correlates on a retry was taken by the earlier attempt`() {
        // given: the earlier attempt moved the token on
        server.expect(requestTo("http://engine/engine-rest/message")).andRespond(withBadRequest())

        // when / then
        assertThatCode {
            underTest.send(EngineCommand.CorrelateMessage(applicationId, "miravelo.contractSigned"), retry)
        }.doesNotThrowAnyException()
    }

    @Test
    fun `completes the user task by its id with typed variables`() {
        // given
        server.expect(requestTo("http://engine/engine-rest/task/task-1/complete"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(jsonPath("$.variables.alternativeFound.value").value(true))
            .andExpect(jsonPath("$.variables.bikeId.value").value("BIKE-100"))
            .andRespond(withSuccess())

        // when
        underTest.send(
            EngineCommand.CompleteUserTask(applicationId, "task-1", mapOf("alternativeFound" to true, "bikeId" to "BIKE-100")),
            firstAttempt,
        )

        // then
        server.verify()
    }

    @Test
    fun `a user task that is gone was completed before`() {
        // given: the engine refuses the completion, and the task no longer exists
        server.expect(requestTo("http://engine/engine-rest/task/task-1/complete")).andRespond(withServerError())
        server.expect(requestTo("http://engine/engine-rest/task/task-1")).andRespond(withStatus(HttpStatus.NOT_FOUND))

        // when / then
        assertThatCode { underTest.send(EngineCommand.CompleteUserTask(applicationId, "task-1", emptyMap()), retry) }
            .doesNotThrowAnyException()
        server.verify()
    }

    @Test
    fun `a refused completion of a task that still exists is an error`() {
        // given
        server.expect(requestTo("http://engine/engine-rest/task/task-1/complete")).andRespond(withServerError())
        server.expect(requestTo("http://engine/engine-rest/task/task-1"))
            .andRespond(withSuccess("""{"id":"task-1"}""", MediaType.APPLICATION_JSON))

        // when / then: the outbox tries again
        assertThatThrownBy { underTest.send(EngineCommand.CompleteUserTask(applicationId, "task-1", emptyMap()), retry) }
            .isInstanceOf(RestClientResponseException::class.java)
    }

    private fun startCommand() =
        EngineCommand.StartProcessByMessage(
            applicationId,
            "miravelo.leasingRequestReceived",
            mapOf("applicationId" to applicationId, "monthlyNetIncome" to 3500.0, "age" to 35),
        )

    private fun metadata(failureCount: Int) =
        OutboxRecordMetadata(applicationId, "cibseven-engine-command", Instant.now(), emptyMap(), failureCount)
}
