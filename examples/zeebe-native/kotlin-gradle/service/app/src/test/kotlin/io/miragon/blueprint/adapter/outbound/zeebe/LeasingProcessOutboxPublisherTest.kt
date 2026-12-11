package io.miragon.blueprint.adapter.outbound.zeebe

import io.camunda.client.api.CamundaFuture
import io.camunda.client.api.ProblemDetail
import io.camunda.client.api.command.ClientStatusException
import io.camunda.client.api.command.CompleteUserTaskCommandStep1
import io.camunda.client.api.command.ProblemException
import io.camunda.client.api.command.PublishMessageCommandStep1
import io.camunda.client.api.command.PublishMessageCommandStep1.PublishMessageCommandStep3
import io.camunda.client.api.response.CompleteUserTaskResponse
import io.camunda.client.api.response.PublishMessageResponse
import io.grpc.Status
import io.miragon.blueprint.adapter.outbound.zeebe.LeasingProcessOutboxPublisher.EngineCommand
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration

class LeasingProcessOutboxPublisherTest {

    private val engine = CamundaClientStub()
    private val underTest = LeasingProcessOutboxPublisher(engine.client)

    private val applicationId = "123e4567-e89b-12d3-a456-426614174000"

    @Test
    fun `publishes a message with an id made of the application and the message name`() {
        // given
        val correlation = mockk<PublishMessageCommandStep1.PublishMessageCommandStep2>()
        val publish = publishCommand(engine.completedFuture(mockk<PublishMessageResponse>()), correlation)

        // when
        underTest.send(EngineCommand.PublishMessage(applicationId, "miravelo.contractSigned"))

        // then
        verify { correlation.correlationKey(applicationId) }
        verify { publish.messageId("$applicationId-miravelo.contractSigned") }
        verify { publish.timeToLive(Duration.ofSeconds(10)) }
        verify { publish.send() }
    }

    @Test
    fun `starts the process with the variables of the start message`() {
        // given
        val publish = publishCommand(engine.completedFuture(mockk<PublishMessageResponse>()))
        val variables = mapOf<String, Any>("applicationId" to applicationId, "age" to 35)

        // when
        underTest.send(EngineCommand.StartProcessByMessage(applicationId, "miravelo.leasingRequestReceived", variables))

        // then
        verify { publish.messageId("$applicationId-miravelo.leasingRequestReceived") }
        verify { publish.variables(variables) }
    }

    @Test
    fun `takes a message Zeebe already holds as delivered`() {
        // given
        publishCommand(failedFuture(ClientStatusException(Status.ALREADY_EXISTS, null)))

        // when / then
        assertThatCode { underTest.send(EngineCommand.PublishMessage(applicationId, "miravelo.contractSigned")) }
            .doesNotThrowAnyException()
    }

    @Test
    fun `throws any other rejection of a message so the outbox tries again`() {
        // given
        publishCommand(failedFuture(ClientStatusException(Status.UNAVAILABLE, null)))

        // when / then
        assertThatThrownBy { underTest.send(EngineCommand.PublishMessage(applicationId, "miravelo.contractSigned")) }
            .isInstanceOf(ClientStatusException::class.java)
    }

    @Test
    fun `completes the user task by its key with the decision`() {
        // given
        val complete = completeCommand(42L, engine.completedFuture(mockk<CompleteUserTaskResponse>()))
        val variables = mapOf<String, Any>("alternativeFound" to true, "bikeId" to "BIKE-901")

        // when
        underTest.send(EngineCommand.CompleteUserTask(applicationId, 42L, variables))

        // then
        verify { complete.variables(variables) }
        verify { complete.send() }
    }

    @Test
    fun `takes a user task that is gone as completed`() {
        // given
        completeCommand(42L, failedFuture(ProblemException(404, "not found", ProblemDetail())))

        // when / then
        assertThatCode { underTest.send(EngineCommand.CompleteUserTask(applicationId, 42L, emptyMap())) }
            .doesNotThrowAnyException()
    }

    @Test
    fun `throws any other rejection of a completion so the outbox tries again`() {
        // given
        completeCommand(42L, failedFuture(ProblemException(503, "unavailable", ProblemDetail())))

        // when / then
        assertThatThrownBy { underTest.send(EngineCommand.CompleteUserTask(applicationId, 42L, emptyMap())) }
            .isInstanceOf(ProblemException::class.java)
    }

    private fun publishCommand(
        result: CamundaFuture<PublishMessageResponse>,
        correlation: PublishMessageCommandStep1.PublishMessageCommandStep2 = mockk(),
    ): PublishMessageCommandStep3 {
        val name = mockk<PublishMessageCommandStep1>()
        val publish = mockk<PublishMessageCommandStep3>()
        every { engine.client.newPublishMessageCommand() } returns name
        every { name.messageName(any()) } returns correlation
        every { correlation.correlationKey(any()) } returns publish
        every { publish.messageId(any()) } returns publish
        every { publish.variables(any<Map<String, Any>>()) } returns publish
        every { publish.timeToLive(any()) } returns publish
        every { publish.send() } returns result
        return publish
    }

    private fun completeCommand(
        userTaskKey: Long,
        result: CamundaFuture<CompleteUserTaskResponse>,
    ): CompleteUserTaskCommandStep1 {
        val complete = mockk<CompleteUserTaskCommandStep1>()
        every { engine.client.newCompleteUserTaskCommand(userTaskKey) } returns complete
        every { complete.variables(any<Map<String, Any>>()) } returns complete
        every { complete.send() } returns result
        return complete
    }

    private fun <T> failedFuture(exception: Exception) = mockk<CamundaFuture<T>> { every { join() } throws exception }
}
