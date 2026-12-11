package io.miragon.blueprint.adapter.inbound.operaton

import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase
import io.miragon.blueprint.application.port.inbound.OrderBikeUseCase.Response
import io.miragon.blueprint.domain.bike.BikeId
import io.miragon.blueprint.domain.bike.OrderId
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.operaton.bpm.client.task.ExternalTask
import org.operaton.bpm.client.task.ExternalTaskService
import org.junit.jupiter.api.Test
import java.util.UUID

class OrderBikeWorkerTest {

    private val useCase = mockk<OrderBikeUseCase>()
    private val underTest = OrderBikeWorker(useCase)

    private val applicationId = ApplicationId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
    private val task = mockk<ExternalTask>(relaxed = true) {
        every { businessKey } returns applicationId.value.toString()
        every { getVariable<String>("bikeId") } returns "BIKE-900"
    }
    private val service = mockk<ExternalTaskService>(relaxed = true)

    @Test
    fun `completes with the order id as output variable`() {

        // given: the bike was available and an order was placed
        every { useCase.orderBike(applicationId, BikeId("BIKE-900")) } returns Response.Ordered(OrderId("ORDER-1"))

        // when: the worker runs
        underTest.execute(task, service)

        // then: the process continues with the `orderId` output variable and no BPMN error is raised
        verify { service.complete(task, mapOf("orderId" to "ORDER-1")) }
        verify(exactly = 0) { service.handleBpmnError(any(), any(), any()) }
    }

    @Test
    fun `raises the bikeUnavailable BPMN error when the dealer cannot deliver the bike`() {

        // given: the dealer has the bike out of stock
        every { useCase.orderBike(applicationId, BikeId("BIKE-900")) } returns Response.Unavailable

        // when: the worker runs
        underTest.execute(task, service)

        // then: the BPMN error is raised and the task is neither completed nor reported as a failure
        verify { service.handleBpmnError(task, "bikeUnavailable", "Bike BIKE-900 is not available at the dealer") }
        verify(exactly = 0) { service.complete(any(), any()) }
        verify(exactly = 0) { service.handleFailure(any<ExternalTask>(), any(), any(), any(), any()) }
    }

    @Test
    fun `reports a failure of the use case with the retry budget of the order`() {

        // given: the dealer is down on the first attempt
        every { task.retries } returns null
        every { useCase.orderBike(applicationId, BikeId("BIKE-900")) } throws IllegalStateException("Dealer is down")

        // when: the worker runs
        underTest.execute(task, service)

        // then: the engine retries the task 3 times, 10 s apart, before it raises an incident
        verify { service.handleFailure(task, "Dealer is down", any(), 3, 10_000L) }
        verify(exactly = 0) { service.complete(any(), any()) }
    }

    @Test
    fun `does not report a failure when the engine does not take the completion`() {

        // given: the order was placed, but the completion does not reach the engine
        every { useCase.orderBike(applicationId, BikeId("BIKE-900")) } returns Response.Ordered(OrderId("ORDER-1"))
        every { service.complete(task, any()) } throws IllegalStateException("Engine is unreachable")

        // when: the worker runs
        underTest.execute(task, service)

        // then: no retry is spent on work that succeeded; the engine delivers the task again once its lock expires
        verify(exactly = 0) { service.handleFailure(any<ExternalTask>(), any(), any(), any(), any()) }
    }
}
